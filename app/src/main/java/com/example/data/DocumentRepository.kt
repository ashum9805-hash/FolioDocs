package com.example.data

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.engine.CloudBlobChunker
import com.example.engine.DocumentContentSerializer
import com.example.engine.LocalFileVault
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.DocumentPayload
import com.example.model.FolioDocument
import com.example.model.SyncStatus
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class DocumentRepository(
    private val db: FirebaseFirestore?,
    val fileVault: LocalFileVault,
    private val networkMonitor: NetworkMonitor,
    private val auth: FirebaseAuth? = null
) {
    constructor(context: Context) : this(
        db = if (runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)) {
            runCatching {
                FirebaseFirestore.getInstance(
                    context.applicationContext.getString(R.string.firestore_database_id)
                ).also { instance ->
                    try {
                        instance.firestoreSettings = firestoreSettings {
                            setLocalCacheSettings(
                                PersistentCacheSettings.newBuilder()
                                    .setSizeBytes(100L * 1024L * 1024L)
                                    .build()
                            )
                        }
                    } catch (_: IllegalStateException) {
                        // Settings already applied for this Firestore instance
                    }
                }
            }.getOrNull()
        } else {
            null
        },
        fileVault = LocalFileVault(context.applicationContext),
        networkMonitor = NetworkMonitor(context.applicationContext),
        auth = if (runCatching { FirebaseApp.getApps(context.applicationContext).isNotEmpty() }.getOrDefault(false)) {
            runCatching { Firebase.auth }.getOrNull()
        } else {
            null
        }
    )

    private data class PreparedCloudState(
        val inlineContentJson: String,
        val payloadChunkCount: Int,
        val binaryChunkCount: Int
    )

    data class RemoteDocumentUpdate(
        val document: FolioDocument,
        val hasPendingWrites: Boolean,
        val isFromCache: Boolean
    )

    class SyncConflictException(
        val remoteDocument: FolioDocument
    ) : Exception("Document was modified on another device.")

    fun currentUserIdOrNull(): String? = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }

    private fun Timestamp.isNewerThan(other: Timestamp): Boolean {
        return seconds > other.seconds || (seconds == other.seconds && nanoseconds > other.nanoseconds)
    }

    private fun requireFirestore(): FirebaseFirestore {
        return db ?: throw IllegalStateException(
            "Cloud sync is unavailable in this build because Firebase (google-services.json) is not configured."
        )
    }

    private fun requireUserId(): String {
        return auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeDocuments(userId: String): Flow<List<DocumentListItem>> {
        val firestore = db ?: return flowOf(emptyList())
        if (userId.isBlank()) return flowOf(emptyList())
        val path = "users/$userId/documents"
        return flow {
            emitAll(
                firestore.collection("users")
                    .document(userId)
                    .collection("documents")
                    .orderBy("updatedAt", Query.Direction.DESCENDING)
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { querySnapshot ->
                        querySnapshot.documents.mapNotNull { docSnap ->
                            val model = docSnap.toObject(
                                FolioDocument::class.java,
                                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                            ) ?: return@mapNotNull null

                            val syncStatus = when {
                                docSnap.metadata.hasPendingWrites() -> SyncStatus.PENDING_UPLOAD
                                docSnap.metadata.isFromCache() -> SyncStatus.OFFLINE_CACHED
                                else -> SyncStatus.SYNCED
                            }
                            val type = model.resolvedType()
                            DocumentListItem(
                                document = model,
                                syncStatus = syncStatus,
                                localFileExists = fileVault.hasLocalFile(model.id, type)
                            )
                        }
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth?.currentUser?.uid == userId) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                        }
                        throw error
                    }
            )
        }
    }

    fun observeDocumentUpdates(userId: String, docId: String): Flow<RemoteDocumentUpdate?> {
        val firestore = db ?: return flowOf(null)
        if (userId.isBlank() || docId.isBlank()) return flowOf(null)
        val path = "users/$userId/documents/$docId"
        return flow {
            emitAll(
                firestore.collection("users")
                    .document(userId)
                    .collection("documents")
                    .document(docId)
                    .snapshots(MetadataChanges.INCLUDE)
                    .map { docSnap ->
                        val model = docSnap.toObject(
                            FolioDocument::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: return@map null
                        RemoteDocumentUpdate(
                            document = model,
                            hasPendingWrites = docSnap.metadata.hasPendingWrites(),
                            isFromCache = docSnap.metadata.isFromCache()
                        )
                    }
                    .catch { error ->
                        val firestoreError = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (firestoreError == null && error is CancellationException) throw error
                        val exceptionToLog = firestoreError ?: (error as? Exception)
                        if (exceptionToLog != null && auth?.currentUser?.uid == userId) {
                            handleFirestoreError(exceptionToLog, OperationType.GET, path)
                        }
                        throw error
                    }
            )
        }
    }

    suspend fun getDocument(userId: String, docId: String): Result<FolioDocument?> {
        val path = "users/$userId/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
            val snap = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
                .get()
                .await()
            val doc = snap.toObject(
                FolioDocument::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(doc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun hydrateDocumentForWorkspace(doc: FolioDocument): Result<FolioDocument> {
        val fileType = doc.resolvedType()
        val needsPayload = doc.payloadChunkCount > 0 && doc.contentJson.isBlank()
        val needsBinary = doc.binaryChunkCount > 0 && !fileVault.hasLocalFile(doc.id, fileType)
        if (!needsPayload && !needsBinary) {
            return Result.success(doc)
        }
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: return Result.success(doc)
        val firestore = db ?: return Result.success(doc)
        if (doc.userId.isNotBlank() && doc.userId != uid) {
            return Result.failure(IllegalStateException("Signed-in user does not own this document."))
        }
        val chunksPath = "users/$uid/documents/${doc.id}/chunks"
        return try {
            val chunksCol = firestore.collection("users").document(uid)
                .collection("documents").document(doc.id)
                .collection("chunks")

            val snap = if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(15_000L) { chunksCol.get().await() }
                    ?: chunksCol.get(Source.CACHE).await()
            } else {
                chunksCol.get(Source.CACHE).await()
            }

            var resolvedContentJson = doc.contentJson
            if (needsPayload) {
                val payloadChunks = snap.documents
                    .filter { it.getString("kind") == "payload" }
                    .mapNotNull { chunkDoc ->
                        val idx = chunkDoc.getLong("index")?.toInt()
                        val data = chunkDoc.getString("data")
                        if (idx != null && !data.isNullOrEmpty()) idx to data else null
                    }
                    .sortedBy { it.first }

                val expectedIndices = (0 until doc.payloadChunkCount).toList()
                val actualIndices = payloadChunks.map { it.first }
                if (actualIndices.size < doc.payloadChunkCount || !actualIndices.containsAll(expectedIndices)) {
                    return Result.failure(
                        IllegalStateException("Cloud chunks are incomplete. Connect to the internet to sync this document.")
                    )
                }
                val orderedPayloadStrings = payloadChunks
                    .filter { it.first in 0 until doc.payloadChunkCount }
                    .map { it.second }
                resolvedContentJson = withContext(Dispatchers.IO) {
                    CloudBlobChunker.reassembleAndDecompressText(orderedPayloadStrings)
                }
            }

            if (needsBinary) {
                val binaryChunks = snap.documents
                    .filter { it.getString("kind") == "binary" }
                    .mapNotNull { chunkDoc ->
                        val idx = chunkDoc.getLong("index")?.toInt()
                        val data = chunkDoc.getString("data")
                        if (idx != null && !data.isNullOrEmpty()) idx to data else null
                    }
                    .sortedBy { it.first }

                val expectedIndices = (0 until doc.binaryChunkCount).toList()
                val actualIndices = binaryChunks.map { it.first }
                if (actualIndices.size >= doc.binaryChunkCount && actualIndices.containsAll(expectedIndices)) {
                    val orderedBinaryStrings = binaryChunks
                        .filter { it.first in 0 until doc.binaryChunkCount }
                        .map { it.second }
                    val rawBytes = withContext(Dispatchers.IO) {
                        CloudBlobChunker.reassembleAndDecompress(orderedBinaryStrings)
                    }
                    if (rawBytes.isNotEmpty()) {
                        fileVault.writeLocalRawBytes(doc.id, fileType, rawBytes)
                    }
                }
            }

            fileVault.ensureLocalFileMaterialized(
                docId = doc.id,
                fileType = fileType,
                contentJson = resolvedContentJson
            )
            Result.success(doc.copy(contentJson = resolvedContentJson))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, chunksPath)
            Result.failure(e)
        }
    }

    suspend fun createDocument(
        title: String,
        fileType: DocFileType,
        folderName: String
    ): Result<FolioDocument> {
        val cleanTitle = title.trim().take(160).ifBlank { "Untitled ${fileType.label}" }
        val payload = DocumentContentSerializer.createStarterPayload(fileType, cleanTitle)
        return createDocumentWithPayload(
            title = cleanTitle,
            fileType = fileType,
            folderName = folderName,
            payload = payload
        )
    }

    suspend fun createDocumentWithPayload(
        title: String,
        fileType: DocFileType,
        folderName: String,
        payload: DocumentPayload,
        sourceUriString: String? = null
    ): Result<FolioDocument> {
        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            val cleanTitle = title.trim().take(160).ifBlank { "Untitled ${fileType.label}" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }
            val fullContentJson = DocumentContentSerializer.serialize(payload)
            val summary = DocumentContentSerializer.computeSummary(payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(payload).coerceIn(1L, 500L)

            val localFile = fileVault.writeLocalDocument(docId, fileType, payload).getOrThrow()
            val sizeBytes = localFile.length().coerceIn(0L, 50_000_000L)

            val cloudState = prepareAndUploadChunks(
                uid = uid,
                docId = docId,
                fileType = fileType,
                fullContentJson = fullContentJson
            )

            val firestoreDoc = FolioDocument(
                id = docId,
                userId = uid,
                title = cleanTitle,
                fileType = fileType.label,
                extension = fileType.extension,
                folderName = cleanFolder,
                summary = summary,
                contentJson = cloudState.inlineContentJson,
                sizeBytes = sizeBytes,
                pageCount = pageCount,
                pinned = false,
                offlineAvailable = true,
                sourceUriString = sourceUriString?.take(1000),
                payloadChunkCount = cloudState.payloadChunkCount,
                binaryChunkCount = cloudState.binaryChunkCount
            )

            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val task = docRef.set(firestoreDoc.toCreateMap())
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.CREATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2500L) { task.await() }
            }
            Result.success(firestoreDoc.copy(contentJson = fullContentJson))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun importFromDeviceUri(uri: Uri, folderName: String = "Imported"): Result<FolioDocument> {
        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            val imported = fileVault.importFromUri(uri, docId).getOrThrow()
            val fullContentJson = DocumentContentSerializer.serialize(imported.payload)
            val summary = DocumentContentSerializer.computeSummary(imported.payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(imported.payload).coerceIn(1L, 500L)

            val cloudState = prepareAndUploadChunks(
                uid = uid,
                docId = docId,
                fileType = imported.fileType,
                fullContentJson = fullContentJson
            )

            val firestoreDoc = FolioDocument(
                id = docId,
                userId = uid,
                title = imported.title.take(160).ifBlank { "Imported Document" },
                fileType = imported.fileType.label,
                extension = imported.fileType.extension,
                folderName = folderName.take(40),
                summary = summary,
                contentJson = cloudState.inlineContentJson,
                sizeBytes = imported.sizeBytes.coerceIn(0L, 50_000_000L),
                pageCount = pageCount,
                pinned = false,
                offlineAvailable = true,
                sourceUriString = uri.toString().take(1000),
                payloadChunkCount = cloudState.payloadChunkCount,
                binaryChunkCount = cloudState.binaryChunkCount
            )

            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val task = docRef.set(firestoreDoc.toCreateMap())
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.CREATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2500L) { task.await() }
            }
            Result.success(firestoreDoc.copy(contentJson = fullContentJson))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncExistingLocalDocuments(docs: List<FolioDocument>) {
        if (docs.isEmpty()) return
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        val firestore = db ?: return
        docs.forEach { doc ->
            val docPath = "users/$uid/documents/${doc.id}"
            try {
                val cloudState = prepareAndUploadChunks(
                    uid = uid,
                    docId = doc.id,
                    fileType = doc.resolvedType(),
                    fullContentJson = doc.contentJson
                )
                val migrated = doc.copy(
                    userId = uid,
                    contentJson = cloudState.inlineContentJson,
                    payloadChunkCount = cloudState.payloadChunkCount,
                    binaryChunkCount = cloudState.binaryChunkCount
                )
                val docRef = firestore.collection("users").document(uid)
                    .collection("documents").document(doc.id)
                val task = docRef.set(migrated.toCreateMap())
                task.addOnFailureListener { err ->
                    handleFirestoreError(err, OperationType.CREATE, docPath)
                }
                if (networkMonitor.isCurrentlyOnline()) {
                    withTimeoutOrNull(2000L) { task.await() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.CREATE, docPath)
            }
        }
    }

    suspend fun saveDocumentEdits(
        docId: String,
        title: String,
        folderName: String,
        fileType: DocFileType,
        payload: DocumentPayload,
        pinned: Boolean = false,
        sourceUriString: String? = null,
        expectedBaseUpdatedAt: Timestamp? = null,
        forceOverwrite: Boolean = false
    ): Result<FolioDocument?> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val cleanTitle = title.trim().take(160).ifBlank { "Untitled Document" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }

            val fullContentJson = DocumentContentSerializer.serialize(payload)
            val summary = DocumentContentSerializer.computeSummary(payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(payload).coerceIn(1L, 500L)

            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val existingSnap = if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { docRef.get().await() }
            } else {
                withTimeoutOrNull(1000L) { docRef.get(Source.CACHE).await() }
            }

            if (networkMonitor.isCurrentlyOnline() &&
                !forceOverwrite &&
                expectedBaseUpdatedAt != null &&
                existingSnap != null &&
                existingSnap.exists() &&
                !existingSnap.metadata.hasPendingWrites()
            ) {
                val serverDoc = existingSnap.toObject(
                    FolioDocument::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                val serverTs = serverDoc?.updatedAt
                if (serverDoc != null && serverTs != null && serverTs.isNewerThan(expectedBaseUpdatedAt)) {
                    val hydratedRemote = hydrateDocumentForWorkspace(serverDoc).getOrElse { serverDoc }
                    if (hydratedRemote.title != cleanTitle ||
                        hydratedRemote.folderName != cleanFolder ||
                        hydratedRemote.contentJson != fullContentJson
                    ) {
                        return Result.failure(SyncConflictException(hydratedRemote))
                    }
                }
            }

            val localFile = fileVault.writeLocalDocument(docId, fileType, payload).getOrThrow()
            val sizeBytes = localFile.length().coerceIn(0L, 50_000_000L)

            val prevPayloadChunks = (existingSnap?.getLong("payloadChunkCount") ?: 0L).toInt()
            val prevBinaryChunks = (existingSnap?.getLong("binaryChunkCount") ?: 0L).toInt()

            val cloudState = prepareAndUploadChunks(
                uid = uid,
                docId = docId,
                fileType = fileType,
                fullContentJson = fullContentJson,
                previousPayloadChunkCount = prevPayloadChunks,
                previousBinaryChunkCount = prevBinaryChunks
            )

            if (existingSnap == null || !existingSnap.exists()) {
                val folioDoc = FolioDocument(
                    id = docId,
                    userId = uid,
                    title = cleanTitle,
                    fileType = fileType.label,
                    extension = fileType.extension,
                    folderName = cleanFolder,
                    summary = summary,
                    contentJson = cloudState.inlineContentJson,
                    sizeBytes = sizeBytes,
                    pageCount = pageCount,
                    pinned = pinned,
                    offlineAvailable = true,
                    sourceUriString = sourceUriString,
                    payloadChunkCount = cloudState.payloadChunkCount,
                    binaryChunkCount = cloudState.binaryChunkCount
                )
                val task = docRef.set(folioDoc.toCreateMap())
                task.addOnFailureListener { err ->
                    handleFirestoreError(err, OperationType.CREATE, docPath)
                }
                if (networkMonitor.isCurrentlyOnline()) {
                    withTimeoutOrNull(2500L) { task.await() }
                }
            } else {
                val updates = mapOf(
                    "title" to cleanTitle,
                    "folderName" to cleanFolder,
                    "summary" to summary,
                    "contentJson" to cloudState.inlineContentJson,
                    "sizeBytes" to sizeBytes,
                    "pageCount" to pageCount,
                    "offlineAvailable" to true,
                    "payloadChunkCount" to cloudState.payloadChunkCount,
                    "binaryChunkCount" to cloudState.binaryChunkCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val task = docRef.update(updates)
                task.addOnFailureListener { err ->
                    handleFirestoreError(err, OperationType.UPDATE, docPath)
                }
                if (networkMonitor.isCurrentlyOnline()) {
                    withTimeoutOrNull(2500L) { task.await() }
                }
            }

            val refreshedDoc = if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(1500L) { docRef.get().await() }
                    ?.toObject(
                        FolioDocument::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    ?.copy(contentJson = fullContentJson)
            } else {
                null
            }
            Result.success(refreshedDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePinned(docId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
            val task = docRef.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateFolder(docId: String, folderName: String): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }
            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
            val task = docRef.update(
                mapOf(
                    "folderName" to cleanFolder,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun softDeleteDocument(docId: String): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
            val task = docRef.update(
                mapOf(
                    "trashedAt" to FieldValue.serverTimestamp(),
                    "pinned" to false,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun restoreDocument(docId: String): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
            val task = docRef.update(
                mapOf(
                    "trashedAt" to null,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.UPDATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun emptyTrash(trashedItems: List<DocumentListItem>): Result<Unit> {
        var firstError: Throwable? = null
        trashedItems.forEach { item ->
            deleteDocument(item.document.id, item.document.resolvedType())
                .onFailure { err -> if (firstError == null) firstError = err }
        }
        return firstError?.let { Result.failure(it) } ?: Result.success(Unit)
    }

    suspend fun deleteDocument(docId: String, fileType: DocFileType): Result<Unit> {
        var docPath = "users/${auth?.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val firestore = requireFirestore()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            fileVault.deleteLocalFile(docId, fileType)
            val docRef = firestore.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
            val chunksCol = docRef.collection("chunks")
            val chunkSnap = if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2500L) { chunksCol.get().await() }
            } else {
                withTimeoutOrNull(1000L) { chunksCol.get(Source.CACHE).await() }
            }
            if (chunkSnap != null && !chunkSnap.isEmpty) {
                chunkSnap.documents.chunked(20).forEach { group ->
                    val batch = firestore.batch()
                    group.forEach { batch.delete(it.reference) }
                    val chunkDeleteTask = batch.commit()
                    chunkDeleteTask.addOnFailureListener { err ->
                        handleFirestoreError(err, OperationType.DELETE, chunksCol.path)
                    }
                    if (networkMonitor.isCurrentlyOnline()) {
                        withTimeoutOrNull(3000L) { chunkDeleteTask.await() }
                    }
                }
            }
            val task = docRef.delete()
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.DELETE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2000L) { task.await() }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    private suspend fun prepareAndUploadChunks(
        uid: String,
        docId: String,
        fileType: DocFileType,
        fullContentJson: String,
        previousPayloadChunkCount: Int = 0,
        previousBinaryChunkCount: Int = 0
    ): PreparedCloudState {
        val (inlineContentJson, payloadChunks) = withContext(Dispatchers.Default) {
            if (fullContentJson.length > CloudBlobChunker.INLINE_JSON_LIMIT) {
                val chunks = CloudBlobChunker.compressTextAndChunk(fullContentJson)
                "" to chunks
            } else {
                fullContentJson to emptyList()
            }
        }

        val binaryChunks = withContext(Dispatchers.IO) {
            if (fileType == DocFileType.PDF) {
                val rawPdfBytes = fileVault.readLocalRawBytesIfWithinLimit(
                    docId = docId,
                    fileType = fileType,
                    maxBytes = CloudBlobChunker.MAX_RAW_CLOUD_BYTES
                )
                if (rawPdfBytes != null) {
                    runCatching { CloudBlobChunker.compressAndChunk(rawPdfBytes) }
                        .getOrElse { emptyList() }
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
        }

        val firestore = requireFirestore()
        val chunksCol = firestore.collection("users").document(uid)
            .collection("documents").document(docId)
            .collection("chunks")

        val operations = mutableListOf<Pair<String, Map<String, Any>?>>()
        payloadChunks.forEachIndexed { index, chunkData ->
            operations += "payload_$index" to mapOf(
                "userId" to uid,
                "docId" to docId,
                "kind" to "payload",
                "index" to index,
                "totalChunks" to payloadChunks.size,
                "data" to chunkData,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
        binaryChunks.forEachIndexed { index, chunkData ->
            operations += "binary_$index" to mapOf(
                "userId" to uid,
                "docId" to docId,
                "kind" to "binary",
                "index" to index,
                "totalChunks" to binaryChunks.size,
                "data" to chunkData,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
        for (staleIdx in payloadChunks.size until previousPayloadChunkCount) {
            operations += "payload_$staleIdx" to null
        }
        for (staleIdx in binaryChunks.size until previousBinaryChunkCount) {
            operations += "binary_$staleIdx" to null
        }

        if (operations.isNotEmpty()) {
            operations.chunked(6).forEach { batchOps ->
                val batch = firestore.batch()
                batchOps.forEach { (chunkId, payloadMap) ->
                    val ref = chunksCol.document(chunkId)
                    if (payloadMap == null) {
                        batch.delete(ref)
                    } else {
                        batch.set(ref, payloadMap)
                    }
                }
                val task = batch.commit()
                task.addOnFailureListener { err ->
                    handleFirestoreError(err, OperationType.WRITE, chunksCol.path)
                }
                if (networkMonitor.isCurrentlyOnline()) {
                    withTimeoutOrNull(8000L) { task.await() }
                }
            }
        }

        return PreparedCloudState(
            inlineContentJson = inlineContentJson,
            payloadChunkCount = payloadChunks.size,
            binaryChunkCount = binaryChunks.size
        )
    }
}
