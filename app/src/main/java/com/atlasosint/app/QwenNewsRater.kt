package com.atlasosint.app

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.Closeable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Runs one local Qwen inference at a time.
 * Callbacks may arrive off the main thread; Android views must be updated on main.
 */
class QwenNewsRater(
    private val modelManager: QwenModelManager,
    private val worker: ExecutorService = Executors.newSingleThreadExecutor()
) : Closeable {
    data class Result(
        val level: Int,
        val label: String,
        val summary: String,
        val rationale: String,
        val facts: String,
        val inferences: String,
        val uncertainties: String,
        val confidence: Double,
        val usedFallback: Boolean
    )

    interface Callback {
        fun onResult(result: Result)

        // Publish the first valid model-produced level before the full explanation is done.
        fun onProgress(level: Int) {}
    }

    private val closed = AtomicBoolean(false)
    private val inFlight = AtomicBoolean(false)
    private val engineRef = AtomicReference<Engine?>(null)
    private val conversationRef = AtomicReference<Conversation?>(null)

    /** Initialize the model engine ahead of the first article rating. Runs on the same
     * single worker as inference, so initialization cannot race with rate() or close().
     */
    fun prepare(onComplete: ((Boolean) -> Unit)? = null) {
        if (closed.get()) {
            onComplete?.invoke(false)
            return
        }
        worker.execute {
            var created: Engine? = null
            val ready = try {
                if (closed.get()) {
                    false
                } else if (engineRef.get()?.isInitialized() == true) {
                    true
                } else {
                    val modelFile = modelManager.installedModel()
                    if (modelFile == null || closed.get()) {
                        false
                    } else {
                        created = Engine(
                            EngineConfig(
                                modelPath = modelFile.absolutePath,
                                backend = Backend.CPU()
                            )
                        )
                        created!!.initialize()
                        if (closed.get()) {
                            created!!.close()
                            false
                        } else if (engineRef.compareAndSet(null, created)) {
                            created = null // ownership transferred to engineRef
                            true
                        } else {
                            created!!.close()
                            created = null
                            engineRef.get()?.isInitialized() == true
                        }
                    }
                }
            } catch (_: Exception) {
                runCatching { created?.close() }
                false
            }
            onComplete?.invoke(ready)
        }
    }

    fun rate(title: String, summary: String, content: String, callback: Callback) {
        if (closed.get() || !inFlight.compareAndSet(false, true)) {
            callback.onResult(failure(title, "AI 模型未能完成有效推理。"))
            return
        }

        worker.execute {
            var conversation: Conversation? = null
            val completed = AtomicBoolean(false)
            val timeoutRef = AtomicReference<ScheduledFuture<*>?>(null)
            fun finish(result: Result) {
                if (!completed.compareAndSet(false, true)) return
                timeoutRef.getAndSet(null)?.cancel(false)
                runCatching { conversation?.close() }
                conversationRef.compareAndSet(conversation, null)
                inFlight.set(false)
                callback.onResult(result)
            }

            try {
                if (closed.get()) {
                    finish(failure(title, "AI 模型未能完成有效推理。"))
                    return@execute
                }
                val modelFile = modelManager.installedModel()
                if (modelFile == null) {
                    finish(failure(title, "AI 模型未能完成有效推理。"))
                    return@execute
                }

                var engine = engineRef.get()
                if (engine == null) {
                    val created = Engine(
                        EngineConfig(
                            modelPath = modelFile.absolutePath,
                            backend = Backend.CPU()
                        )
                    )
                    created.initialize()
                    if (engineRef.compareAndSet(null, created)) {
                        engine = created
                    } else {
                        created.close()
                        engine = engineRef.get()
                    }
                }
                val readyEngine = engine ?: error("LiteRT-LM 引擎初始化失败")

                if (closed.get()) {
                    finish(failure(title, "AI 模型未能完成有效推理。"))
                    return@execute
                }

                val activeConversation = readyEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(SYSTEM_INSTRUCTION),
                        samplerConfig = SamplerConfig(topK = 20, topP = 0.8, temperature = 0.1)
                    )
                )
                conversation = activeConversation
                conversationRef.set(activeConversation)

                val prompt = buildPrompt(title, summary, content)
                timeoutRef.set(inferenceTimeout.schedule({
                    finish(failure(title, "AI 模型未能完成有效推理。"))
                }, INFERENCE_TIMEOUT_SECONDS, TimeUnit.SECONDS))
                activeConversation.sendMessageAsync(prompt, object : MessageCallback {
                    private val response = StringBuilder()
                    private var progressReported = false

                    override fun onMessage(message: Message) {
                        message.contents.contents
                            .filterIsInstance<Content.Text>()
                            .forEach { response.append(it.text) }

                        if (!progressReported) {
                            val partialLevel = PARTIAL_LEVEL.find(response.toString())
                                ?.groupValues?.getOrNull(1)?.toIntOrNull()
                            if (partialLevel != null && partialLevel in 1..5) {
                                progressReported = true
                                runCatching { callback.onProgress(partialLevel) }
                            }
                        }
                    }

                    override fun onDone() {
                        val parsed = QwenRatingOutput.parse(response.toString())
                        finish(parsed?.toResult() ?: failure(title, "AI 模型未能完成有效推理。"))
                    }

                    override fun onError(throwable: Throwable) {
                        finish(failure(title, "AI 模型未能完成有效推理。"))
                    }
                })
            } catch (_: Exception) {
                finish(failure(title, "AI 模型未能完成有效推理。"))
            }
        }
    }

    private fun failure(title: String, reason: String): Result = Result(
        level = 0,
        label = "AI 评级失败",
        summary = title,
        rationale = reason,
        facts = "",
        inferences = "",
        uncertainties = "未获得有效的模型输出；本条没有正式评级。",
        confidence = 0.0,
        usedFallback = false
    )

    private fun buildPrompt(title: String, summary: String, content: String): String =
        """
        请对下面这条新闻报道进行事件级别评估。只评估报道中实际发生或正在发生的事件，不因单个敏感词、国家名称或政治立场抬高等级。
        等级必须始终给出 1 到 5 的整数：1 极低、2 低、3 中等、4 高、5 极高。
        结合事件性质、行为主体、实际行动、影响范围、战略后果和可验证事实判断。信息不完整时仍给出当前最合理等级，但必须把未知和推断写入 uncertainties，不得把缺少伤亡数字直接视为低影响。
        为了更快返回：summary 用一句话（不超过40个汉字）；rationale 不超过80个汉字；facts、inferences、uncertainties 各用简短要点（每项不超过50个汉字）。confidence 是 0 到 1 的小数，表示对本次判断的把握，不得用低置信度代替等级。
        只输出一个 JSON 对象，不要 Markdown、代码围栏或额外文字，字段必须为：
        {"level":1,"summary":"事件核心概述","rationale":"评级依据","facts":"报道明确事实","inferences":"分析推断","uncertainties":"未知与限制","confidence":0.0}

        标题：$title
        摘要：$summary
        正文：${content.take(MAX_PROMPT_CONTENT_CHARS)}
        """.trimIndent()

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        worker.execute {
            runCatching { conversationRef.getAndSet(null)?.close() }
            runCatching { engineRef.getAndSet(null)?.close() }
        }
        worker.shutdown()
    }

    companion object {
        // Bound on-device prefill so the first rating can be produced sooner.
        private const val MAX_PROMPT_CONTENT_CHARS = 4_000
        private val PARTIAL_LEVEL = Regex("\\\"level\\\"\\s*:\\s*([1-5])")
        // Prevent one stalled native inference from blocking every queued article forever.
        private const val INFERENCE_TIMEOUT_SECONDS = 90L
        private val inferenceTimeout = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "qwen-inference-timeout").apply { isDaemon = true }
        }
        private const val SYSTEM_INSTRUCTION =
            "你是严谨的公开信息事件分析员。区分事实与推断，按实际影响评估，不夸大、不低估。"
    }
}

internal data class QwenRatingOutput(
    val level: Int,
    val summary: String,
    val rationale: String,
    val facts: String,
    val inferences: String,
    val uncertainties: String,
    val confidence: Double
) {
    fun toResult() = QwenNewsRater.Result(
        level = level,
        label = when (level) {
            5 -> "极高"
            4 -> "高"
            3 -> "中等"
            2 -> "低"
            else -> "极低"
        },
        summary = summary,
        rationale = rationale,
        facts = facts,
        inferences = inferences,
        uncertainties = uncertainties,
        confidence = confidence,
        usedFallback = false
    )

    companion object {
        private val STRING_FIELD = Regex("\"([a-z]+)\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

        fun parse(raw: String): QwenRatingOutput? {
            val text = raw.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            val level = Regex("\"level\"\\s*:\\s*(\\d+)").find(text)
                ?.groupValues?.get(1)?.toIntOrNull() ?: return null
            val confidence = Regex("\"confidence\"\\s*:\\s*(0(?:\\.\\d+)?|1(?:\\.0+)?)")
                .find(text)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
            val fields = STRING_FIELD.findAll(text).associate { match ->
                match.groupValues[1] to unescapeJsonString(match.groupValues[2])
            }
            val summary = fields["summary"].orEmpty()
            val rationale = fields["rationale"].orEmpty()
            if (level !in 1..5 || confidence !in 0.0..1.0 ||
                summary.isBlank() || rationale.isBlank()
            ) return null

            return QwenRatingOutput(
                level = level,
                summary = summary,
                rationale = rationale,
                facts = fields["facts"].orEmpty(),
                inferences = fields["inferences"].orEmpty(),
                uncertainties = fields["uncertainties"].orEmpty(),
                confidence = confidence
            )
        }

        private fun unescapeJsonString(value: String): String =
            Regex("\\\\(u[0-9a-fA-F]{4}|[\"\\\\/bfnrt])").replace(value) { match ->
                when (val escape = match.groupValues[1]) {
                    "\"" -> "\""
                    "\\\\" -> "\\\\"
                    "/" -> "/"
                    "b" -> "\b"
                    "f" -> "\u000C"
                    "n" -> "\n"
                    "r" -> "\r"
                    "t" -> "\t"
                    else -> escape.removePrefix("u").toInt(16).toChar().toString()
                }
            }
    }
}
