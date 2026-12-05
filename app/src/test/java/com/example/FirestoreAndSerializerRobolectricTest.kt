package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalGuestStore
import com.example.data.OperationType
import com.example.data.handleFirestoreError
import com.example.engine.DocumentContentSerializer
import com.example.engine.LocalFileVault
import com.example.model.DocFileType
import com.example.model.DocumentPayload
import com.example.model.PdfAnnotation
import com.example.model.PdfPageData
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirestoreAndSerializerRobolectricTest {

    @Test
    fun serializerHandlesCorruptJsonAndLongUnicodeRoundTrip() {
        // Corrupt / malformed JSON payloads degrade cleanly to valid defaults
        DocFileType.entries.forEach { type ->
            val fromCorrupt = DocumentContentSerializer.deserialize(type, "{not valid json!!!")
            val fromEmpty = DocumentContentSerializer.deserialize(type, "")
            when (type) {
                DocFileType.TXT -> {
                    assertTrue(fromCorrupt is DocumentPayload.TxtContent)
                    assertTrue(fromEmpty is DocumentPayload.TxtContent)
                }
                DocFileType.DOCX -> {
                    assertTrue((fromCorrupt as DocumentPayload.DocxContent).blocks.isNotEmpty())
                    assertTrue((fromEmpty as DocumentPayload.DocxContent).blocks.isNotEmpty())
                }
                DocFileType.PPTX -> {
                    assertTrue((fromCorrupt as DocumentPayload.PptxContent).slides.isNotEmpty())
                    assertTrue((fromEmpty as DocumentPayload.PptxContent).slides.isNotEmpty())
                }
                DocFileType.PDF -> {
                    assertTrue((fromCorrupt as DocumentPayload.PdfContent).pages.isNotEmpty())
                    assertTrue((fromEmpty as DocumentPayload.PdfContent).pages.isNotEmpty())
                }
            }
        }

        // Long Unicode PDF payload with annotations round-trips faithfully
        val originalPdf = DocumentPayload.PdfContent(
            pages = listOf(
                PdfPageData(
                    pageNumber = 1,
                    heading = "日本語タイトル • 🚀",
                    body = "Long Unicode body — العربية • ".repeat(200),
                    annotations = listOf(
                        PdfAnnotation(text = "Approved ✓", xFraction = 0.25f, yFraction = 0.4f)
                    )
                )
            ),
            hasNativeBinary = true
        )
        val json = DocumentContentSerializer.serialize(originalPdf)
        val restored = DocumentContentSerializer.deserialize(DocFileType.PDF, json) as DocumentPayload.PdfContent
        assertEquals(originalPdf.hasNativeBinary, restored.hasNativeBinary)
        assertEquals(originalPdf.pages[0].heading, restored.pages[0].heading)
        assertEquals(originalPdf.pages[0].body, restored.pages[0].body)
        assertEquals("Approved ✓", restored.pages[0].annotations[0].text)
    }

    @Test
    fun firestoreErrorHandlerCapturesPermissionDeniedAndOfflineFailures() {
        val permDenied = FirebaseFirestoreException(
            "Missing or insufficient permissions.",
            FirebaseFirestoreException.Code.PERMISSION_DENIED
        )
        val wrappedPerm = RuntimeException("Repository failure", CancellationException("inner", permDenied))
        val permJson = JSONObject(
            handleFirestoreError(wrappedPerm, OperationType.UPDATE, "users/u1/documents/doc1")
        )
        assertEquals("update", permJson.getString("operationType"))
        assertEquals("users/u1/documents/doc1", permJson.getString("path"))
        assertTrue(permJson.getString("error").contains("permissions"))

        val unavailable = FirebaseFirestoreException(
            "Unavailable: network offline",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )
        val netJson = JSONObject(
            handleFirestoreError(unavailable, OperationType.LIST, "users/u1/documents")
        )
        assertEquals("list", netJson.getString("operationType"))
        assertTrue(netJson.getString("error").contains("offline"))
    }

    @Test
    fun localGuestStoreImportsPersistsAndDrainsOfflineDocuments() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vault = LocalFileVault(context)
        val store = LocalGuestStore(context, vault)

        val tempTxt = File(context.cacheDir, "sample_unicode_note.txt")
        tempTxt.writeText("Offline browsing note — 日本語 🚀")

        val imported = store.importFromUri(Uri.fromFile(tempTxt)).getOrThrow()
        assertEquals(DocFileType.TXT, imported.resolvedType())
        assertTrue(imported.createdAt != null)
        assertTrue(imported.updatedAt != null)

        val listed = store.observeDocuments().first()
        assertTrue(listed.any { it.document.id == imported.id })

        store.togglePinned(imported.id)
        val pinnedList = store.observeDocuments().first()
        assertTrue(pinnedList.first { it.document.id == imported.id }.document.pinned)

        val drained = store.drainDocumentsForCloudSync()
        assertTrue(drained.any { it.id == imported.id })
        assertTrue(store.observeDocuments().first().isEmpty())
    }
}
