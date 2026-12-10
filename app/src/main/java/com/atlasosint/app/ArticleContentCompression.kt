package com.atlasosint.app

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

internal object ArticleContentCompression {
    fun compress(value: String): ByteArray {
        val output = ByteArrayOutputStream()
        DeflaterOutputStream(output).use { it.write(value.toByteArray(Charsets.UTF_8)) }
        return output.toByteArray()
    }

    fun decompress(value: ByteArray): String {
        val output = ByteArrayOutputStream()
        InflaterInputStream(ByteArrayInputStream(value)).use { stream ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
            }
        }
        return output.toByteArray().toString(Charsets.UTF_8)
    }
}
