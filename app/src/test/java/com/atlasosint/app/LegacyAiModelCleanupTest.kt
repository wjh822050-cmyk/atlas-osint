package com.atlasosint.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyAiModelCleanupTest {
    @Test
    fun removesLegacyModelAndPartialDownloadButPreservesUnrelatedFiles() {
        val root = Files.createTempDirectory("atlas-ai-cleanup-").toFile()
        try {
            val modelDirectory = File(root, "models").apply { mkdirs() }
            val model = File(modelDirectory, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm")
                .apply { writeText("legacy model") }
            val partial = File(modelDirectory, "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm.part")
                .apply { writeText("partial download") }
            val unrelated = File(modelDirectory, "keep.txt").apply { writeText("keep") }

            assertTrue(LegacyAiModelCleanup.remove(root))
            assertFalse(model.exists())
            assertFalse(partial.exists())
            assertTrue(unrelated.exists())
        } finally {
            root.deleteRecursively()
        }
    }
}
