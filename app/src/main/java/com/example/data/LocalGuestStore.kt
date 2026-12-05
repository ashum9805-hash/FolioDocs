package com.example.data

import android.content.Context
import android.net.Uri
import com.example.engine.DocumentContentSerializer
import com.example.engine.LocalFileVault
import com.example.model.DocFileType
import com.example.model.DocumentListItem
import com.example.model.FolioDocument
import com.example.model.SyncStatus
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class LocalGuestStore(
    private val context: Context,
    val fileVault: LocalFileVault
) {
    private val indexFile: File
        get() = File(context.filesDir, "guest_vault_index.json")

    private val _docs = MutableStateFlow<List<FolioDocument>>(loadFromDisk())

    fun observeDocuments(): Flow<List<DocumentListItem>> = _docs.asStateFlow().map { list ->
        list.map { doc ->
            DocumentListItem(
                document = doc,
                syncStatus = SyncStatus.OFFLINE_CACHED,
                localFileExists = fileVault.hasLocalFile(doc.id, doc.resolvedType())
            )
        }
    }

    fun getDocument(docId: String): FolioDocument? = _docs.value.firstOrNull { it.id == docId }

    suspend fun importFromUri(uri: Uri): Result<FolioDocument> = withContext(Dispatchers.IO) {
        val docId = "doc_" + UUID.randomUUID().toString().replace("-", "").take(16)
        fileVault.importFromUri(uri, docId).map { imported ->
            val contentJson = DocumentContentSerializer.serialize(imported.payload)
            val summary = DocumentContentSerializer.computeSummary(imported.payload).take(400)
            val pageCount = DocumentContentSerializer.computePageCount(imported.payload).coerceIn(1L, 500L)
            val now = Timestamp.now()
            val doc = FolioDocument(
                id = docId,
                userId = "guest",
                title = imported.title.take(160).ifBlank { "Imported Document" },
                fileType = imported.fileType.label,
                extension = imported.fileType.extension,
                folderName = "Device",
                summary = summary,
                contentJson = contentJson,
                sizeBytes = imported.sizeBytes.coerceIn(0L, 50_000_000L),
                pageCount = pageCount,
                pinned = false,
                offlineAvailable = true,
                sourceUriString = uri.toString().take(1000),
                createdAt = now,
                updatedAt = now
            )
            val updated = listOf(doc) + _docs.value
            _docs.value = updated
            saveToDisk(updated)
            doc
        }
    }

    suspend fun deleteDocument(docId: String, fileType: DocFileType) = withContext(Dispatchers.IO) {
        fileVault.deleteLocalFile(docId, fileType)
        val updated = _docs.value.filterNot { it.id == docId }
        _docs.value = updated
        saveToDisk(updated)
    }

    suspend fun moveToTrash(docId: String) = withContext(Dispatchers.IO) {
        val now = Timestamp.now()
        val updated = _docs.value.map {
            if (it.id == docId) it.copy(trashedAt = now, pinned = false, updatedAt = now) else it
        }
        _docs.value = updated
        saveToDisk(updated)
    }

    suspend fun restoreFromTrash(docId: String) = withContext(Dispatchers.IO) {
        val now = Timestamp.now()
        val updated = _docs.value.map {
            if (it.id == docId) it.copy(trashedAt = null, updatedAt = now) else it
        }
        _docs.value = updated
        saveToDisk(updated)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        val toDelete = _docs.value.filter { it.inTrash() }
        toDelete.forEach { fileVault.deleteLocalFile(it.id, it.resolvedType()) }
        val updated = _docs.value.filterNot { it.inTrash() }
        _docs.value = updated
        saveToDisk(updated)
    }

    suspend fun togglePinned(docId: String) = withContext(Dispatchers.IO) {
        val updated = _docs.value.map {
            if (it.id == docId) it.copy(pinned = !it.pinned) else it
        }
        _docs.value = updated
        saveToDisk(updated)
    }

    suspend fun drainDocumentsForCloudSync(): List<FolioDocument> = withContext(Dispatchers.IO) {
        val snapshot = _docs.value
        if (snapshot.isNotEmpty()) {
            _docs.value = emptyList()
            if (indexFile.exists()) indexFile.delete()
        }
        snapshot
    }

    private fun loadFromDisk(): List<FolioDocument> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tsSeconds = obj.optLong("updatedAtSec", System.currentTimeMillis() / 1000L)
                    val ts = Timestamp(tsSeconds, 0)
                    val trashedAtSec = obj.optLong("trashedAtSec", -1L)
                    val trashedTs = if (trashedAtSec > 0L) Timestamp(trashedAtSec, 0) else null
                    add(
                        FolioDocument(
                            id = obj.optString("id"),
                            userId = "guest",
                            title = obj.optString("title"),
                            fileType = obj.optString("fileType", "TXT"),
                            extension = obj.optString("extension", "txt"),
                            folderName = obj.optString("folderName", "Device"),
                            summary = obj.optString("summary", ""),
                            contentJson = obj.optString("contentJson", ""),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            pageCount = obj.optLong("pageCount", 1L),
                            pinned = obj.optBoolean("pinned", false),
                            offlineAvailable = true,
                            sourceUriString = obj.optString("sourceUriString").takeIf { it.isNotBlank() },
                            trashedAt = trashedTs,
                            createdAt = ts,
                            updatedAt = ts
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToDisk(docs: List<FolioDocument>) {
        try {
            val arr = JSONArray()
            docs.forEach { doc ->
                arr.put(
                    JSONObject().apply {
                        put("id", doc.id)
                        put("title", doc.title)
                        put("fileType", doc.fileType)
                        put("extension", doc.extension)
                        put("folderName", doc.folderName)
                        put("summary", doc.summary)
                        put("contentJson", doc.contentJson)
                        put("sizeBytes", doc.sizeBytes)
                        put("pageCount", doc.pageCount)
                        put("pinned", doc.pinned)
                        put("sourceUriString", doc.sourceUriString.orEmpty())
                        put("updatedAtSec", doc.updatedAt?.seconds ?: (System.currentTimeMillis() / 1000L))
                        if (doc.trashedAt != null) {
                            put("trashedAtSec", doc.trashedAt.seconds)
                        }
                    }
                )
            }
            indexFile.writeText(arr.toString())
        } catch (_: Exception) {
        }
    }
}
