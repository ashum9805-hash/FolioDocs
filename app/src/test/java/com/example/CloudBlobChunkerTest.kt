package com.example

import com.example.engine.CloudBlobChunker
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CloudBlobChunkerTest {

    @Test
    fun roundTripLargeUnicodeText_compressesAndReassemblesExact() {
        val original = ("FolioDocs cloud chunk test • 日本語 • العربية • €100\n").repeat(20_000)
        assertTrue(original.length > CloudBlobChunker.INLINE_JSON_LIMIT)

        val chunks = CloudBlobChunker.compressTextAndChunk(original)
        assertTrue(chunks.isNotEmpty())
        chunks.forEach { chunk ->
            assertTrue(chunk.length <= CloudBlobChunker.CHUNK_CHAR_LIMIT)
        }

        val restored = CloudBlobChunker.reassembleAndDecompressText(chunks)
        assertEquals(original, restored)
    }

    @Test
    fun roundTripIncompressibleBinaryAcrossMultipleChunks_reassemblesExact() {
        // 1.1 MB pseudo-random binary forces multiple 500k-char chunks even after GZIP
        val randomBytes = Random(42).nextBytes(1_100_000)
        val chunks = CloudBlobChunker.compressAndChunk(randomBytes)

        assertTrue("Expected >= 2 chunks for 1.1MB random binary, got ${chunks.size}", chunks.size >= 2)
        chunks.forEach { chunk ->
            assertTrue(chunk.length <= CloudBlobChunker.CHUNK_CHAR_LIMIT)
        }

        val restored = CloudBlobChunker.reassembleAndDecompress(chunks)
        assertArrayEquals(randomBytes, restored)
    }
}
