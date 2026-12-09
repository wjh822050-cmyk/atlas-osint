package com.atlasosint.app

import android.content.Context
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import java.security.MessageDigest
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.math.sqrt

/**
 * On-device multilingual semantic multi-label classifier.
 *
 * Uses multilingual-e5-small embeddings and compares the meaning of each article
 * with bilingual category descriptions. It runs locally; no article text is sent
 * to a classification API.
 */
class SemanticNewsClassifier(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val modelDirectory = File(appContext.filesDir, "semantic-model")
    private val modelFile = File(modelDirectory, "multilingual-e5-small-int8.onnx")
    private val tokenizerFile = File(modelDirectory, "tokenizer.json")

    private val environment: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null
    private var tokenizer: HuggingFaceTokenizer? = null
    private val embeddingCache = mutableMapOf<String, FloatArray>()
    private val dynamicCategories = linkedSetOf<String>()
    @Volatile private var downloadsAllowed = true
    @Volatile private var activeConnection: HttpsURLConnection? = null

    fun resumeDownloads() {
        downloadsAllowed = true
    }

    fun cancelActiveDownload() {
        downloadsAllowed = false
        activeConnection?.disconnect()
    }

    val isReady: Boolean
        get() = session != null && tokenizer != null

    val hasCachedModelFiles: Boolean
        get() = modelFile.isFile && tokenizerFile.isFile

    /**
     * Bump this number only when the classification model or category semantics change.
     * The archive uses it to reclassify old records once, not on every app launch.
     */
    val classificationVersion: Int = 1

    @Synchronized
    fun initialize(existingCategories: Collection<String> = emptyList()) {
        if (isReady) {
            dynamicCategories.addAll(existingCategories.filterNot { it in CATEGORY_DESCRIPTIONS })
            return
        }
        ensureForeground()
        modelDirectory.mkdirs()
        downloadIfNeeded(
            MODEL_URL,
            modelFile,
            MODEL_SHA256
        )
        ensureForeground()
        downloadIfNeeded(
            TOKENIZER_URL,
            tokenizerFile,
            TOKENIZER_SHA256
        )
        ensureForeground()

        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(2)
        options.setInterOpNumThreads(1)
        val createdSession = try {
            environment.createSession(modelFile.absolutePath, options)
        } finally {
            options.close()
        }
        val createdTokenizer = try {
            HuggingFaceTokenizer.newInstance(
                tokenizerFile.toPath(),
                mapOf(
                    "maxLength" to MAX_TOKEN_LENGTH.toString(),
                    "modelMaxLength" to MAX_TOKEN_LENGTH.toString(),
                    "truncation" to "true"
                )
            )
        } catch (error: Exception) {
            createdSession.close()
            throw error
        }
        if (!downloadsAllowed) {
            createdTokenizer.close()
            createdSession.close()
            throw InterruptedException("应用已离开前台，停止模型初始化")
        }
        session = createdSession
        tokenizer = createdTokenizer
        dynamicCategories.addAll(existingCategories.filterNot { it in CATEGORY_DESCRIPTIONS })
    }

    @Synchronized
    fun classify(title: String, summary: String, existingCategories: Collection<String> = emptyList()): List<String> {
        check(isReady) { "多语言语义模型尚未就绪" }
        dynamicCategories.addAll(existingCategories.filterNot { it in CATEGORY_DESCRIPTIONS })

        val articleText = listOf(title, summary)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .take(MAX_ARTICLE_TEXT_LENGTH)
        val articleVector = embed("query: $articleText")

        val candidates = (CATEGORY_DESCRIPTIONS.keys + dynamicCategories).distinct()
        val scored = candidates.map { name ->
            val description = CATEGORY_DESCRIPTIONS[name] ?: dynamicDescription(name)
            name to cosine(articleVector, categoryVector(name, description))
        }

        val fixedMatches = scored
            .filter { it.first in CATEGORY_DESCRIPTIONS && it.second >= FIXED_CATEGORY_THRESHOLD }
            .sortedByDescending { it.second }
            .map { it.first }

        val dynamicMatches = scored
            .filter { it.first !in CATEGORY_DESCRIPTIONS && it.second >= DYNAMIC_CATEGORY_THRESHOLD }
            .sortedByDescending { it.second }
            .map { it.first }

        if (fixedMatches.isNotEmpty()) {
            return (fixedMatches + dynamicMatches).distinct()
        }
        if (dynamicMatches.isNotEmpty()) {
            return dynamicMatches.take(2)
        }

        val bestFixed = scored
            .filter { it.first in CATEGORY_DESCRIPTIONS }
            .maxByOrNull { it.second }
        if (bestFixed != null && bestFixed.second >= MINIMUM_FIXED_MATCH) {
            return listOf(bestFixed.first)
        }

        val newCategory = deriveDynamicCategory(title, summary)
        dynamicCategories.add(newCategory)
        embeddingCache.remove(newCategory)
        return listOf(newCategory)
    }

    private fun categoryVector(name: String, description: String): FloatArray {
        return embeddingCache.getOrPut(name) {
            embed("passage: $description")
        }
    }

    private fun embed(text: String): FloatArray {
        val activeSession = checkNotNull(session)
        val activeTokenizer = checkNotNull(tokenizer)
        val encoding = activeTokenizer.encode(text)
        val ids = encoding.ids
        val mask = encoding.attentionMask
        require(ids.isNotEmpty() && ids.size == mask.size) { "分词结果无效" }

        val idsTensor = createLongTensor(ids)
        val maskTensor = createLongTensor(mask)
        val typeIdsTensor = createLongTensor(LongArray(ids.size))
        val inputTensors = linkedMapOf<String, OnnxTensor>()
        try {
            activeSession.inputNames.forEach { inputName ->
                when (inputName) {
                    "input_ids" -> inputTensors[inputName] = idsTensor
                    "attention_mask" -> inputTensors[inputName] = maskTensor
                    "token_type_ids" -> inputTensors[inputName] = typeIdsTensor
                    else -> throw IllegalStateException("模型包含不支持的输入：$inputName")
                }
            }
            activeSession.run(inputTensors).use { result ->
                val output = result[0].value as? OnnxTensor
                    ?: throw IllegalStateException("模型没有返回有效的向量")
                val shape = (output.info as TensorInfo).shape
                require(shape.size == 3 && shape[0] == 1L) {
                    "模型输出维度不符合预期：${shape.contentToString()}"
                }
                val sequenceLength = shape[1].toInt()
                val hiddenSize = shape[2].toInt()
                val values = output.floatBuffer
                val vector = FloatArray(hiddenSize)
                var validTokens = 0
                for (tokenIndex in 0 until sequenceLength) {
                    if (tokenIndex < mask.size && mask[tokenIndex] != 0L) {
                        val offset = tokenIndex * hiddenSize
                        for (dimension in 0 until hiddenSize) {
                            vector[dimension] += values.get(offset + dimension)
                        }
                        validTokens++
                    }
                }
                require(validTokens > 0) { "模型没有得到有效文本向量" }
                for (dimension in vector.indices) vector[dimension] /= validTokens.toFloat()
                normalize(vector)
                return vector
            }
        } finally {
            idsTensor.close()
            maskTensor.close()
            typeIdsTensor.close()
        }
    }

    private fun createLongTensor(values: LongArray): OnnxTensor {
        val bytes = ByteBuffer.allocateDirect(values.size * java.lang.Long.BYTES)
            .order(ByteOrder.nativeOrder())
        val buffer: LongBuffer = bytes.asLongBuffer()
        buffer.put(values)
        buffer.flip()
        return OnnxTensor.createTensor(
            environment,
            buffer,
            longArrayOf(1L, values.size.toLong())
        )
    }

    private fun normalize(vector: FloatArray) {
        val norm = sqrt(vector.sumOf { (it * it).toDouble() }).toFloat()
        if (norm > 0f) {
            for (index in vector.indices) vector[index] /= norm
        }
    }

    private fun cosine(left: FloatArray, right: FloatArray): Float {
        val size = minOf(left.size, right.size)
        var score = 0f
        for (index in 0 until size) score += left[index] * right[index]
        return score
    }

    private fun deriveDynamicCategory(title: String, summary: String): String {
        var topic = title.trim()
            .replace(Regex("""^(突发|快讯|独家|最新消息|消息称|报道说)[：:，,\s]*"""), "")
            .replace(Regex("""(?i)^(breaking|update|exclusive|latest|report):?\s*"""), "")

        val chineseActions = listOf(
            "重申", "宣布", "提出", "发表", "发布", "出台", "公布", "推动", "讨论",
            "警告", "呼吁", "批准", "通过", "签署", "启动", "调整", "回应", "表示", "指出"
        )
        val chineseAction = chineseActions.map { topic.indexOf(it) to it }
            .filter { it.first >= 0 }
            .minByOrNull { it.first }
        if (chineseAction != null) {
            topic = topic.substring(chineseAction.first + chineseAction.second.length)
        } else {
            val englishAction = Regex(
                """(?i)\b(announces?|announced|proposes?|proposed|releases?|released|issues?|issued|approves?|approved|rejects?|rejected|warns?|warned|calls for|backs|backs|launches?|launched|says|said|reports?|reported)\b"""
            ).find(topic)
            if (englishAction != null) topic = topic.substring(englishAction.range.last + 1)
        }

        topic = topic.substringBefore(Regex("""[。！？!?；;|]""").find(topic)?.value ?: "\u0000")
            .replace(Regex("""(?i)^\s*(a|an|the|new|latest|about|on|regarding|over|to)\s+"""), "")
            .replace(Regex("""^[，。！？；：、,;:\s-]+"""), "")
            .trim()
        if (topic.length < 3) topic = summary.trim().take(40)
        if (topic.length > MAX_DYNAMIC_CATEGORY_LENGTH) {
            topic = topic.take(MAX_DYNAMIC_CATEGORY_LENGTH).trim()
        }
        return topic.ifBlank { title.trim().take(MAX_DYNAMIC_CATEGORY_LENGTH).ifBlank { summary.trim().take(MAX_DYNAMIC_CATEGORY_LENGTH) } }
    }

    private fun dynamicDescription(name: String): String =
        "A specific news topic, event, policy, dispute, or development concerning $name."

    private fun ensureForeground() {
        if (!downloadsAllowed) {
            throw InterruptedException("应用已离开前台，暂停模型初始化")
        }
    }

    private fun downloadIfNeeded(url: String, destination: File, expectedSha256: String) {
        ensureForeground()
        val marker = File(destination.parentFile, destination.name + ".verified")
        if (destination.isFile && marker.isFile && marker.readText().trim() == expectedSha256) return

        if (destination.isFile && sha256(destination).equals(expectedSha256, ignoreCase = true)) {
            marker.writeText(expectedSha256)
            return
        }

        if (!downloadsAllowed) throw InterruptedException("应用已离开前台，暂停模型下载")
        val temporary = File(destination.parentFile, destination.name + ".part")
        temporary.delete()
        val connection = (URL(url).openConnection() as HttpsURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.9.0")
        }
        activeConnection = connection
        try {
            if (!downloadsAllowed) throw InterruptedException("应用已离开前台，暂停模型下载")
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("模型文件下载失败：HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                temporary.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (!downloadsAllowed) throw InterruptedException("应用已离开前台，暂停模型下载")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
            }
            val actualHash = sha256(temporary)
            require(actualHash.equals(expectedSha256, ignoreCase = true)) {
                "模型文件校验失败，已拒绝加载"
            }
            if (destination.exists()) destination.delete()
            check(temporary.renameTo(destination)) { "无法保存模型文件" }
            marker.writeText(expectedSha256)
        } finally {
            activeConnection = null
            connection.disconnect()
            temporary.delete()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    }

    @Synchronized
    override fun close() {
        tokenizer?.close()
        tokenizer = null
        session?.close()
        session = null
        embeddingCache.clear()
    }

    companion object {
        private const val MAX_TOKEN_LENGTH = 512
        private const val MAX_ARTICLE_TEXT_LENGTH = 8_000
        private const val MAX_DYNAMIC_CATEGORY_LENGTH = 42
        private const val FIXED_CATEGORY_THRESHOLD = 0.62f
        private const val DYNAMIC_CATEGORY_THRESHOLD = 0.78f
        private const val MINIMUM_FIXED_MATCH = 0.50f

        private const val MODEL_URL =
            "https://huggingface.co/Xenova/multilingual-e5-small/resolve/main/onnx/model_quantized.onnx"
        private const val MODEL_SHA256 =
            "f80102d3f2a1229f387d3c81909990d8945513e347b0eab049f7de3c6f98c193"
        private const val TOKENIZER_URL =
            "https://huggingface.co/intfloat/multilingual-e5-small/resolve/main/onnx/tokenizer.json"
        private const val TOKENIZER_SHA256 =
            "0b44a9d7b51c3c62626640cda0e2c2f70fdacdc25bbbd68038369d14ebdf4c39"

        private val CATEGORY_DESCRIPTIONS = linkedMapOf(
            "政治" to "Government, public policy, elections, political parties, leaders exercising state power, legislation, policy papers, executive orders, domestic political institutions, and political decision-making. 政府政策、选举、政党、政治制度、政策文稿、行政命令、立法和国家权力决策。",
            "军事与安全" to "Armed forces, defense policy, military strategy, weapons, military deployments, Indo-Pacific defense posture, deterrence, armed conflict, intelligence, terrorism, national security, and defense capabilities. 军队、国防政策、军事战略、武器部署、印太防务态势、威慑、战争冲突、情报和国家安全。",
            "司法" to "Courts, prosecutions, criminal investigations, trials, judgments, legal accountability, war-crimes proceedings, constitutional law, and law enforcement institutions. 法院、起诉、刑事调查、审判、判决、法律责任、战争罪追责和执法。",
            "国际关系" to "Diplomacy, relations between states, Indo-Pacific and Asia-Pacific regional affairs, alliances, international negotiations, treaties, sanctions between countries, summits, and multilateral institutions. 国家间外交、印太与亚太地区事务、联盟、国际谈判、条约、制裁、峰会和多边组织。",
            "经济与金融" to "Macroeconomics, finance, banking, markets, trade, tariffs, taxation, public budgets, employment, inflation, investment, and economic policy. 宏观经济、金融、银行、市场、贸易、关税、税收、财政、就业和投资。",
            "科技与产业" to "Scientific research, technology development, artificial intelligence, semiconductors, computing, telecommunications, cybersecurity, manufacturing, and industrial policy. 科学研究、技术发展、人工智能、半导体、计算机、通信、网络安全和产业政策。",
            "社会与民生" to "Civil society, social movements, protests, migration, demographics, public services, housing, labor, inequality, crime, and everyday living conditions. 社会运动、抗议、移民、人口、公共服务、住房、劳动、贫困和民生。",
            "历史" to "Historical events, historical records, archives, historical research, historical figures in context, and interpretation of past periods. 历史事件、史料、档案、历史研究和历史时期。",
            "历史争议事件" to "Contested or politically sensitive historical events, disputed historical narratives, state violence, political repression, mass movements, and public memory controversies, including the 1989 Tiananmen events and June Fourth. 有争议或政治敏感的历史事件、历史叙事争议、国家暴力、政治镇压、群众运动和公共记忆争议，包括六四事件、天安门事件和八九民运。",
            "环境与气候" to "Climate change, environmental protection, pollution, biodiversity, ecosystems, natural disasters, energy transition, and environmental regulation. 气候变化、环境保护、污染、生物多样性、生态系统、自然灾害和能源转型。",
            "健康与医学" to "Medicine, healthcare systems, diseases, epidemics, vaccines, public health, hospitals, medical research, and health policy. 医学、医疗体系、疾病、疫情、疫苗、公共卫生、医院和卫生政策。",
            "教育、文化与体育" to "Schools, universities, education policy, research institutions, arts, media, literature, film, music, cultural heritage, sports, and competitions. 学校、大学、教育政策、艺术、媒体、文学、电影、音乐、文化遗产和体育赛事。"
        )
    }
}
