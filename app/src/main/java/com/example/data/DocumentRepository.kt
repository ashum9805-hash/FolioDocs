package com.example.data

import android.content.Context
import android.net.Uri
import com.example.R
import com.example.engine.DocumentContentSerializer
import com.example.engine.LocalFileVault
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.DocumentPayload
import com.example.model.FolioDocument
import com.example.model.SyncStatus
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class DocumentRepository(
    private val db: FirebaseFirestore,
    val fileVault: LocalFileVault,
    private val networkMonitor: NetworkMonitor,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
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
        },
        fileVault = LocalFileVault(context.applicationContext),
        networkMonitor = NetworkMonitor(context.applicationContext)
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    fun observeDocuments(userId: String): Flow<List<DocumentListItem>> {
        if (userId.isBlank()) return flowOf(emptyList())
        val path = "users/$userId/documents"
        return flow {
            emitAll(
                db.collection("users")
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
                        if (exceptionToLog != null && auth.currentUser?.uid == userId) {
                            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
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
            check(uid == userId) { "Signed-in user changed; refusing cross-user read." }
            val snap = db.collection("users").document(uid)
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

    suspend fun createDocument(
        title: String,
        fileType: DocFileType,
        folderName: String
    ): Result<FolioDocument> {
        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim().take(160).ifBlank { "Untitled ${fileType.label}" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }
            val payload = DocumentContentSerializer.createStarterPayload(fileType, cleanTitle)
            val contentJson = DocumentContentSerializer.serialize(payload).take(450_000)
            val summary = DocumentContentSerializer.computeSummary(payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(payload).coerceIn(1L, 500L)

            val localFile = fileVault.writeLocalDocument(docId, fileType, payload).getOrThrow()
            val sizeBytes = localFile.length().coerceIn(0L, 50_000_000L)

            val folioDoc = FolioDocument(
                id = docId,
                userId = uid,
                title = cleanTitle,
                fileType = fileType.label,
                extension = fileType.extension,
                folderName = cleanFolder,
                summary = summary,
                contentJson = contentJson,
                sizeBytes = sizeBytes,
                pageCount = pageCount,
                pinned = false,
                offlineAvailable = true,
                sourceUriString = null
            )

            val docRef = db.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val task = docRef.set(folioDoc.toCreateMap())
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.CREATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2500L) { task.await() }
            }
            Result.success(folioDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun importFromDeviceUri(uri: Uri, folderName: String = "Imported"): Result<FolioDocument> {
        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            val imported = fileVault.importFromUri(uri, docId).getOrThrow()
            val contentJson = DocumentContentSerializer.serialize(imported.payload).take(450_000)
            val summary = DocumentContentSerializer.computeSummary(imported.payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(imported.payload).coerceIn(1L, 500L)

            val folioDoc = FolioDocument(
                id = docId,
                userId = uid,
                title = imported.title.take(160).ifBlank { "Imported Document" },
                fileType = imported.fileType.label,
                extension = imported.fileType.extension,
                folderName = folderName.take(40),
                summary = summary,
                contentJson = contentJson,
                sizeBytes = imported.sizeBytes.coerceIn(0L, 50_000_000L),
                pageCount = pageCount,
                pinned = false,
                offlineAvailable = true,
                sourceUriString = uri.toString().take(1000)
            )

            val docRef = db.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val task = docRef.set(folioDoc.toCreateMap())
            task.addOnFailureListener { err ->
                handleFirestoreError(err, OperationType.CREATE, docPath)
            }
            if (networkMonitor.isCurrentlyOnline()) {
                withTimeoutOrNull(2500L) { task.await() }
            }
            Result.success(folioDoc)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun syncExistingLocalDocuments(docs: List<FolioDocument>) {
        if (docs.isEmpty()) return
        val uid = auth.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        docs.forEach { doc ->
            val docPath = "users/$uid/documents/${doc.id}"
            try {
                val migrated = doc.copy(userId = uid)
                val docRef = db.collection("users").document(uid)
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
        sourceUriString: String? = null
    ): Result<FolioDocument?> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val cleanTitle = title.trim().take(160).ifBlank { "Untitled Document" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }

            val localFile = fileVault.writeLocalDocument(docId, fileType, payload).getOrThrow()
            val contentJson = DocumentContentSerializer.serialize(payload).take(450_000)
            val summary = DocumentContentSerializer.computeSummary(payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(payload).coerceIn(1L, 500L)
            val sizeBytes = localFile.length().coerceIn(0L, 50_000_000L)

            val docRef = db.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path

            val existingSnap = withTimeoutOrNull(1500L) { docRef.get().await() }
            if (existingSnap == null || !existingSnap.exists()) {
                val folioDoc = FolioDocument(
                    id = docId,
                    userId = uid,
                    title = cleanTitle,
                    fileType = fileType.label,
                    extension = fileType.extension,
                    folderName = cleanFolder,
                    summary = summary,
                    contentJson = contentJson,
                    sizeBytes = sizeBytes,
                    pageCount = pageCount,
                    pinned = pinned,
                    offlineAvailable = true,
                    sourceUriString = sourceUriString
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
                    "contentJson" to contentJson,
                    "sizeBytes" to sizeBytes,
                    "pageCount" to pageCount,
                    "offlineAvailable" to true,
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
            Result.success(null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun togglePinned(docId: String, pinned: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val docRef = db.collection("users").document(uid)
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
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            val cleanFolder = folderName.trim().take(40).ifBlank { "Workspace" }
            val docRef = db.collection("users").document(uid)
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

    suspend fun deleteDocument(docId: String, fileType: DocFileType): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/documents/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "Document ID cannot be blank" }
            fileVault.deleteLocalFile(docId, fileType)
            val docRef = db.collection("users").document(uid)
                .collection("documents").document(docId)
            docPath = docRef.path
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
}
