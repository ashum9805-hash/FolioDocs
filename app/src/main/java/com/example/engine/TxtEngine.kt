package com.example.engine

import com.example.model.DocumentPayload
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

object TxtEngine {

    fun readTxt(inputStream: InputStream): DocumentPayload.TxtContent {
        val text = inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        return DocumentPayload.TxtContent(text = text)
    }

    fun writeTxt(content: DocumentPayload.TxtContent, outputStream: OutputStream) {
        outputStream.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
            writer.write(content.text)
        }
    }
}
