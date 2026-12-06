package com.atlasosint.app.core.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.time.Instant

/** Local privacy-conscious rotating log. It never writes evidence text, URLs, or credentials. */
object AtlasLogger {
    private const val TAG = "AtlasOSINT"
    private const val MAX_FILE_BYTES = 512 * 1024L
    private const val ROTATED_FILES = 3
    @Volatile private var logFile: File? = null

    fun initialize(context: Context) {
        synchronized(this) {
            // Always bind to the current application context. This also keeps isolated
            // Android test/application contexts from sharing a stale file handle.
            val directory = File(context.applicationContext.filesDir, "logs")
            logFile = if (directory.exists() || directory.mkdirs()) {
                File(directory, "atlas.log")
            } else {
                null
            }
        }
        info("logger_initialized")
    }

    fun info(event: String) = write(Log.INFO, "INFO", event, null)
    fun warn(event: String) = write(Log.WARN, "WARN", event, null)
    fun error(event: String, throwable: Throwable? = null) =
        write(Log.ERROR, "ERROR", event, throwable)
    fun fatal(event: String, throwable: Throwable) =
        write(Log.ASSERT, "FATAL", event, throwable)

    private fun write(priority: Int, level: String, event: String, throwable: Throwable?) {
        val safeEvent = event.filter { it.isLetterOrDigit() || it in "_-. " }.take(100)
        val exceptionType = throwable?.javaClass?.simpleName?.take(80)
        val stack = throwable?.stackTrace?.take(8)?.joinToString(" <- ") { frame ->
            frame.className.substringAfterLast('.') + "." + frame.methodName + ":" + frame.lineNumber
        }.orEmpty()
        val line = buildString {
            append(Instant.now().toString())
            append(" ")
            append(level)
            append(" ")
            append(safeEvent)
            if (!exceptionType.isNullOrBlank()) append(" exception=").append(exceptionType)
            if (stack.isNotBlank()) append(" stack=").append(stack)
            append('\n')
        }

        when (priority) {
            Log.INFO -> Log.i(TAG, safeEvent)
            Log.WARN -> Log.w(TAG, safeEvent)
            Log.ERROR -> Log.e(TAG, safeEvent)
            else -> Log.wtf(TAG, safeEvent)
        }
        synchronized(this) {
            val file = logFile ?: return
            try {
                rotateIfNeeded(file, line.toByteArray(Charsets.UTF_8).size)
                file.appendText(line, Charsets.UTF_8)
            } catch (_: IOException) {
                Log.e(TAG, "log_write_failed")
            } catch (_: SecurityException) {
                Log.e(TAG, "log_write_denied")
            }
        }
    }

    private fun rotateIfNeeded(file: File, nextBytes: Int) {
        if (!file.exists() || file.length() + nextBytes <= MAX_FILE_BYTES) return
        File(file.parentFile, "atlas." + ROTATED_FILES + ".log").delete()
        for (index in ROTATED_FILES - 1 downTo 1) {
            val source = File(file.parentFile, "atlas." + index + ".log")
            if (source.exists()) source.renameTo(File(file.parentFile, "atlas." + (index + 1) + ".log"))
        }
        file.renameTo(File(file.parentFile, "atlas.1.log"))
        file.createNewFile()
    }
}

/** Records the last uncaught exception locally, then delegates to Android's normal handler. */
object CrashRecorder {
    @Volatile private var installed = false

    @Synchronized
    fun install() {
        if (installed) return
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            AtlasLogger.fatal("uncaught_exception_thread_" + thread.name.take(40), error)
            previous?.uncaughtException(thread, error)
        }
        installed = true
    }
}
