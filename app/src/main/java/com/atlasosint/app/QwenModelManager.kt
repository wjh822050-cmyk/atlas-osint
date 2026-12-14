package com.atlasosint.app

import android.content.Context
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HttpsURLConnection

/**
 * Downloads the pinned Qwen3 INT4 artifact into app-private storage.
 *
 * The model is deliberately kept outside the APK. A downloaded file is only
 * promoted to the final path after its exact byte count and SHA-256 are verified.
 */
object QwenModelArtifact {
    const val FILE_NAME = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm"
    const val REVISION = "e6bb3e4a1eb3f663153f0c1c12b735d64be657a7"
    const val EXPECTED_SIZE_BYTES = 344_671_744L
    const val SHA256 = "03e7da1eb1108b50dffaa9bb52cc7bcbad2eb0c66ca990267f480c1e545d2856"
    const val DOWNLOAD_URL =
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/$REVISION/$FILE_NAME"

    internal fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    internal fun isValidFile(file: File): Boolean =
        file.isFile &&
            file.length() == EXPECTED_SIZE_BYTES &&
            runCatching { sha256(file) == SHA256 }.getOrDefault(false)
}

/**
 * A cancellable, single-download manager for the pinned local model.
 * Callbacks run on the manager's worker thread; UI callers must post to main.
 */
class QwenModelManager(
    context: Context,
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
) : Closeable {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.filesDir, "models")
    private val modelFile = File(modelDirectory, QwenModelArtifact.FILE_NAME)
    private val activeConnection = AtomicReference<HttpURLConnection?>(null)
    private val closed = AtomicBoolean(false)
    @Volatile private var validatedModel: File? = null
    @Volatile private var validatedLength: Long = -1L
    @Volatile private var validatedModified: Long = -1L

    /**
     * Verify the large model artifact once per file version. Rating every news
     * item must not re-hash the entire ~329 MiB model on every inference.
     */
    @Synchronized
    fun installedModel(): File? {
        if (!modelFile.isFile) {
            clearValidationCache()
            return null
        }
        val length = modelFile.length()
        val modified = modelFile.lastModified()
        if (validatedModel == modelFile &&
            validatedLength == length &&
            validatedModified == modified
        ) return modelFile

        clearValidationCache()
        if (!QwenModelArtifact.isValidFile(modelFile)) return null

        validatedModel = modelFile
        validatedLength = length
        validatedModified = modified
        return modelFile
    }

    /** Cheap UI check only; full integrity validation stays on the model worker. */
    fun hasModelFile(): Boolean =
        modelFile.isFile && modelFile.length() == QwenModelArtifact.EXPECTED_SIZE_BYTES

    @Synchronized
    private fun rememberValidatedModel() {
        validatedModel = modelFile
        validatedLength = modelFile.length()
        validatedModified = modelFile.lastModified()
    }

    @Synchronized
    private fun clearValidationCache() {
        validatedModel = null
        validatedLength = -1L
        validatedModified = -1L
    }

    interface Callback {
        fun onProgress(downloadedBytes: Long, totalBytes: Long)
        fun onComplete(modelFile: File)
        fun onCancelled()
        fun onError(error: Exception)
    }

    class DownloadTask internal constructor(private val cancelAction: () -> Unit) {
        fun cancel() = cancelAction()
    }

    fun download(callback: Callback): DownloadTask {
        check(!closed.get()) { "模型管理器已关闭" }

        val cancelled = AtomicBoolean(false)
        val taskRef = AtomicReference<FutureTask<Unit>?>(null)
        val task = FutureTask<Unit> {
            var connection: HttpsURLConnection? = null
            val partialFile = File(modelDirectory, "${QwenModelArtifact.FILE_NAME}.part")
            try {
                if (cancelled.get()) {
                    callback.onCancelled()
                    return@FutureTask
                }
                if (QwenModelArtifact.isValidFile(modelFile)) {
                    rememberValidatedModel()
                    callback.onComplete(modelFile)
                    return@FutureTask
                }

                if (!modelDirectory.exists() && !modelDirectory.mkdirs()) {
                    throw java.io.IOException("无法创建模型存储目录")
                }
                if (partialFile.exists() && !partialFile.delete()) {
                    throw java.io.IOException("无法清理上次未完成的模型文件")
                }

                connection = (URL(QwenModelArtifact.DOWNLOAD_URL).openConnection() as HttpsURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 20_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/octet-stream")
                    setRequestProperty("User-Agent", "ATLAS-OSINT-Android")
                }
                activeConnection.set(connection)
                if (cancelled.get() || Thread.currentThread().isInterrupted) {
                    throw InterruptedIOException("模型下载已取消")
                }

                val responseCode = connection.responseCode
                if (responseCode !in 200..299) {
                    throw java.io.IOException("模型服务器返回 HTTP $responseCode")
                }

                val responseLength = connection.contentLengthLong
                if (responseLength > 0 && responseLength != QwenModelArtifact.EXPECTED_SIZE_BYTES) {
                    throw java.io.IOException("模型文件大小不符：服务器声明 $responseLength 字节")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(partialFile).buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var lastReported = 0L
                        while (true) {
                            if (cancelled.get() || Thread.currentThread().isInterrupted) {
                                throw InterruptedIOException("模型下载已取消")
                            }
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            digest.update(buffer, 0, count)
                            downloaded += count
                            if (downloaded - lastReported >= 512 * 1024) {
                                callback.onProgress(downloaded, QwenModelArtifact.EXPECTED_SIZE_BYTES)
                                lastReported = downloaded
                            }
                        }
                    }
                }

                if (downloaded != QwenModelArtifact.EXPECTED_SIZE_BYTES) {
                    throw java.io.IOException("模型文件大小校验失败：实际 $downloaded 字节")
                }
                val actualHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (!actualHash.equals(QwenModelArtifact.SHA256, ignoreCase = true)) {
                    throw java.io.IOException("模型 SHA-256 校验失败，已拒绝安装")
                }
                if (cancelled.get()) throw InterruptedIOException("模型下载已取消")

                if (modelFile.exists() && !modelFile.delete()) {
                    throw java.io.IOException("无法替换旧模型文件")
                }
                if (!partialFile.renameTo(modelFile)) {
                    throw java.io.IOException("模型文件校验通过，但无法完成本地安装")
                }
                // The download path has already verified exact size and SHA-256.
                // Cache that verification instead of hashing the 329 MiB file again.
                rememberValidatedModel()
                callback.onProgress(downloaded, QwenModelArtifact.EXPECTED_SIZE_BYTES)
                callback.onComplete(modelFile)
            } catch (error: Exception) {
                partialFile.delete()
                if (cancelled.get() || error is InterruptedIOException || Thread.currentThread().isInterrupted) {
                    callback.onCancelled()
                } else {
                    callback.onError(error)
                }
            } finally {
                activeConnection.compareAndSet(connection, null)
                connection?.disconnect()
            }
        }
        taskRef.set(task)
        worker.execute(task)

        return DownloadTask {
            cancelled.set(true)
            activeConnection.get()?.disconnect()
        }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            activeConnection.getAndSet(null)?.disconnect()
            worker.shutdownNow()
        }
    }
}
