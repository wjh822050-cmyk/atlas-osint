package com.atlasosint.app

import java.io.File

/**
 * Removes the legacy Qwen model downloaded by older app versions.
 * Only the known model and its interrupted download are deleted.
 */
internal object LegacyAiModelCleanup {
    private const val MODEL_DIRECTORY = "models"
    private const val MODEL_FILE_NAME = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"

    fun remove(filesDir: File): Boolean {
        val directory = File(filesDir, MODEL_DIRECTORY)
        val artifacts = listOf(
            File(directory, MODEL_FILE_NAME),
            File(directory, "$MODEL_FILE_NAME.part")
        )
        var success = true
        artifacts.forEach { file ->
            if (file.exists() && !file.delete()) success = false
        }
        if (directory.exists() && directory.list()?.isEmpty() == true && !directory.delete()) {
            success = false
        }
        return success
    }
}
