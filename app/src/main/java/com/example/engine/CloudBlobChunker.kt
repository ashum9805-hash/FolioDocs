package com.example.engine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Compresses large payloads and native document binaries with GZIP + Base64
 * and splits them into Firestore-safe string chunks (< 1 MiB document limit).
 */
object CloudBlobChunker {

    const val INLINE_JSON_LIMIT = 450_000
    const val CHUNK_CHAR_LIMIT = 500_000
    const val MAX_CHUNKS = 50
    const val MAX_RAW_CLOUD_BYTES = 15_000_000L

    fun compressAndChunk(rawBytes: ByteArray): List<String> {
        if (rawBytes.isEmpty()) return emptyList()
        val compressed = gzipCompress(rawBytes)
        val encoded = encodeBase64(compressed)
        if (encoded.isEmpty()) return emptyList()
        val chunks = encoded.chunked(CHUNK_CHAR_LIMIT)
        require(chunks.size <= MAX_CHUNKS) {
            "Compressed document exceeds cloud sync chunk limit (${chunks.size}/$MAX_CHUNKS)."
        }
        return chunks
    }

    fun compressTextAndChunk(text: String): List<String> {
        return compressAndChunk(text.toByteArray(StandardCharsets.UTF_8))
    }

    fun reassembleAndDecompress(chunks: List<String>): ByteArray {
        if (chunks.isEmpty()) return ByteArray(0)
        val joined = chunks.joinToString(separator = "")
        val compressed = decodeBase64(joined)
        return gzipDecompress(compressed)
    }

    fun reassembleAndDecompressText(chunks: List<String>): String {
        val bytes = reassembleAndDecompress(chunks)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun gzipCompress(input: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { gzip ->
            gzip.write(input)
        }
        return bos.toByteArray()
    }

    private fun gzipDecompress(compressed: ByteArray): ByteArray {
        val bis = ByteArrayInputStream(compressed)
        val bos = ByteArrayOutputStream()
        GZIPInputStream(bis).use { gzip ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = gzip.read(buffer)
                if (read == -1) break
                bos.write(buffer, 0, read)
            }
        }
        return bos.toByteArray()
    }

    private const val BASE64_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private val BASE64_DECODE_TABLE = IntArray(256) { -1 }.apply {
        for (i in BASE64_ALPHABET.indices) {
            this[BASE64_ALPHABET[i].code] = i
        }
    }

    internal fun encodeBase64(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i++].toInt() and 0xFF
            val hasB1 = i < data.size
            val b1 = if (hasB1) data[i++].toInt() and 0xFF else 0
            val hasB2 = i < data.size
            val b2 = if (hasB2) data[i++].toInt() and 0xFF else 0

            out.append(BASE64_ALPHABET[b0 ushr 2])
            out.append(BASE64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            out.append(if (hasB1) BASE64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)] else '=')
            out.append(if (hasB2) BASE64_ALPHABET[b2 and 0x3F] else '=')
        }
        return out.toString()
    }

    internal fun decodeBase64(encoded: String): ByteArray {
        if (encoded.isEmpty()) return ByteArray(0)
        val out = ByteArrayOutputStream((encoded.length * 3) / 4)
        var buffer = 0
        var bitsCollected = 0
        for (ch in encoded) {
            if (ch == '=') break
            val code = ch.code
            if (code >= BASE64_DECODE_TABLE.size) continue
            val value = BASE64_DECODE_TABLE[code]
            if (value < 0) continue
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.write((buffer ushr bitsCollected) and 0xFF)
            }
        }
        return out.toByteArray()
    }
}
