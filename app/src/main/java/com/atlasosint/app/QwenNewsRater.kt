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
                        val modelResult = parsed?.toResult() ?: failure(title, "AI 模型未能完成有效推理。")
                        finish(calibrateAgainstDeterministicSignals(modelResult, title, summary, content))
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

    /**
     * Explicit deterministic signals act as a floor for the small on-device model.
     * Weak/no-match rules never lower or replace the model's assessment.
     */
    private fun calibrateAgainstDeterministicSignals(
        model: Result, title: String, summary: String, content: String
    ): Result {
        val ruleLevel = NewsEventRating.classify(title, summary, content).level
        if (ruleLevel !in 3..5 || ruleLevel <= model.level) return model
        val label = when (ruleLevel) { 5 -> "极高"; 4 -> "高"; else -> "中等" }
        return model.copy(
            level = ruleLevel,
            label = label,
            rationale = (model.rationale + " 本地规则校准：报道包含明确的重大影响事件信号。").take(240)
        )
    }

    private fun buildPrompt(title: String, summary: String, content: String): String =
        """
        请评估新闻中事件本身的现实影响，不评估新闻来源可信度、报道热度或所谓情报价值。
        必须按以下固定锚点给出 1 到 5 的整数，不得把“没有伤亡数字”“尚未独立核实”或“影响仍在发展”自动判为低级：
        1 极低：娱乐、消费、体育赛果、常规发布等几乎没有公共事务后果的内容。
        2 低：局部、常规、可控的行政/治安/商业事件，影响范围有限且没有明显外溢。
        3 中等：具有实质公共影响的国家政策或法律变化、全国选举结果、重要司法裁决、重大外交行动、显著地区冲突、全国性大规模抗议、重要宏观经济决定。
        4 高：国家级政治危机或政权变化、重大跨境军事行动/战争、广泛经济或外交冲击、关键基础设施大范围中断、重大灾害或大规模伤亡。
        5 极高：系统性或灾难性后果，例如核战争、国家金融体系崩溃、全球性大流行、极大规模伤亡、多个国家关键基础设施同时遭受严重冲击。
        按实际行动、行为主体、地理范围、持续时间、受影响人口/国家、关键系统和可预见后果综合判断。单纯提及国家/领导人/战争关键词不能抬高等级；国家级政策和外交/军事行动即使没有伤亡数字，也不能默认低级。
        对威胁、计划、提议或预测，评估其当前已发生的行为及其所述潜在影响，不得把尚未发生的结果写成事实；把未证实内容放入 uncertainties，不用降低影响等级来表达不确定性。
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
            "你是严谨的公开信息事件影响评估员。严格使用用户给出的五级影响锚点；事实、推断和不确定性分开表达；不得因缺少伤亡数字或低置信度而自动给低分。"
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
