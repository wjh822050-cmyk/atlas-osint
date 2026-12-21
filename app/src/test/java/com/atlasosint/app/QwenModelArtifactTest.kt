package com.atlasosint.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class QwenModelArtifactTest {
    @Test
    fun sha256MatchesKnownDigest() {
        val file = File.createTempFile("atlas-qwen-hash", ".txt")
        try {
            file.writeText("abc")
            assertEquals(
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                QwenModelArtifact.sha256(file)
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun partialFileIsNeverAcceptedAsInstalledModel() {
        val file = File.createTempFile("atlas-qwen-partial", ".litertlm")
        try {
            file.writeText("partial")
            assertFalse(QwenModelArtifact.isValidFile(file))
        } finally {
            file.delete()
        }
    }
}
