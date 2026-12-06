package com.atlasosint.app

import com.atlasosint.app.core.logging.AtlasLogger
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AtlasLoggerTest {
    @Test
    fun writesLocalLogEvents() {
        val context = RuntimeEnvironment.getApplication()
        AtlasLogger.initialize(context)
        AtlasLogger.info("database_ready")
        val log = File(context.filesDir, "logs/atlas.log")
        assertTrue(log.exists())
        assertTrue(log.readText().contains("database_ready"))
    }
}
