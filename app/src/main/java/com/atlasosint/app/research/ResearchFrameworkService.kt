package com.atlasosint.app.research

import android.net.Uri
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Tool
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns one user question into an editable, source-backed research framework.
 * This is preparation for research, not a final intelligence assessment.
 */
object ResearchFrameworkService {
    private const val MODEL_NAME = "gemini-3.8-flash"
    private const val REQUEST_TIMEOUT_MS = 90_000L
    private const val MAX_SOURCES = 15

    fun generate(question: String): ResearchTaskDraft {
        require(question.isNotBlank()) { "请先输入一个研究问题" }

        val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MODEL_NAME,
            tools = listOf(Tool.googleSearch())
        )

        val response = runBlocking {
            withTimeout(REQUEST_TIMEOUT_MS) {
                model.generateContent(buildPrompt(question))
            }
        }

        val responseText = response.text
            ?: throw IllegalStateException("联网检索服务没有返回研究框架")
        val metadata = response.candidates.firstOrNull()?.groundingMetadata
            ?: throw IllegalStateException("本次回答没有 Google Search 检索记录，不能作为联网研究结果")

        val indexedSources = metadata.groundingChunks.orEmpty().map { chunk ->
            val web = chunk.web
            val uri = web?.uri.orEmpty().trim()
            if (uri.isBlank() || (!uri.startsWith("https://") && !uri.startsWith("http://"))) {
                null
            } else {
                val title = web?.title?.takeIf { it.isNotBlank() }
                    ?: Uri.parse(uri).host
                    ?: uri
                ResearchSource(title = title, uri = uri)
            }
        }

        val sources = indexedSources.filterNotNull()
            .distinctBy { it.uri }
            .take(MAX_SOURCES)

        if (sources.isEmpty()) {
            throw IllegalStateException("Google Search 没有返回可打开的来源链接，未生成研究草案")
        }

        val citations = metadata.groundingSupports.orEmpty().mapNotNull { support ->
            val excerpt = support.segment?.text?.trim().orEmpty()
            val supportedSources = support.groundingChunkIndices.orEmpty()
                .mapNotNull { index -> indexedSources.getOrNull(index) }
                .distinctBy { it.uri }
            if (excerpt.isNotBlank() && supportedSources.isNotEmpty()) {
                ResearchCitation(excerpt, supportedSources)
            } else {
                null
            }
        }.distinctBy { citation ->
            citation.excerpt + citation.sources.joinToString("|") { it.uri }
        }.take(40)

        return parseFramework(
            rawText = responseText,
            question = question,
            sources = sources,
            citations = citations,
            suggestionsHtml = metadata.searchEntryPoint?.renderedContent.orEmpty()
        )
    }

    private fun buildPrompt(question: String): String {
        val today = LocalDate.now()
        return """
            你是 ATLAS OSINT 的研究需求准备助手。你的工作是：针对用户提出的一个研究问题，先联网检索公开资料，再自动填好研究任务框架。不要要求用户自己填写这些空缺。

            必须使用 Google Search 工具进行本次实时公开网络检索，不得只凭模型记忆作答。请先理解问题，再自动拆分并执行多角度检索。检索时优先寻找：
            1. 能直接回答问题的最新公开事实、事件和时间线；
            2. 研究对象及其背景、职责、活动和历史发展；
            3. 相关国家、机构、组织、人物、企业及其公开角色；
            4. 相关政策、行动或事件的背景、原因、各方公开立场和影响；
            5. 官方文件、一手资料，以及能够相互核对的不同可靠媒体或专业资料。
            根据具体问题选择真正相关的资料，不要为了凑数列出无关信息。

            当前日期：$today

            填充要求：
            - 研究对象：根据问题和检索资料识别实际对象。如果用户只写“某个国家”或“某个组织”，不要擅自替用户挑一个；应联网找出最相关的候选对象，列为候选并明确需要用户选择。
            - 研究主题：根据本次检索到的具体信息填写，不要只输出宽泛标签。
            - 时间范围：给出明确的起止日期。若用户写“近期/最近/目前/最新”，默认建议过去30天，并把它标为可修改的暂定范围；若研究问题本身是历史问题，应采用与主题相称的历史时间范围。
            - 地理范围：根据研究对象和资料自动填写国家、地区或全球范围；没有足够证据时明确标记待确认。
            - 初步背景梳理：用具体信息概括本次检索发现的背景、主要进展和关键时间点。
            - 可能涉及的参与者：列出公开资料中实际出现的国家、机构、组织或人物，并简述角色；无法确认的角色要标记待核实。
            - 核心问题：给出4至8个与本次主题直接相关、可继续调查和回答的问题，而不是套用通用模板。
            - 研究重点与待核实事项：指出现阶段资料的缺口、不同来源的分歧、尚未证实的说法，以及下一步值得查证的方向。
            - 区分来源支持的事实、来源观点和分析推断。不得把推断写成事实。
            - 不得编造日期、人物、机构、参与者、动机、来源或具体事件。无法从公开资料核实的内容写“待核实”。
            - 不要写最终结论或情报报告；只生成可由用户审核和修改的研究框架。

            只返回一个合法 JSON 对象，不要 Markdown 代码围栏，也不要在 JSON 之外添加文字。字段如下：
            {
              "title": "研究任务名称",
              "researchObject": "研究对象或有来源支持的候选对象",
              "topics": ["具体研究主题"],
              "timeRange": "带明确起止日期的建议时间范围",
              "geographicScope": "具体地理范围",
              "researchOverview": "根据公开检索资料整理的初步背景和主要进展",
              "potentialActors": ["参与者及其公开角色；不确定项标记待核实"],
              "coreQuestions": ["与本次主题相关的具体调查问题"],
              "researchFocus": "研究重点、证据缺口、来源分歧和待核实事项"
            }

            用户原始研究问题：
            $question
        """.trimIndent()
    }

    private fun parseFramework(
        rawText: String,
        question: String,
        sources: List<ResearchSource>,
        citations: List<ResearchCitation>,
        suggestionsHtml: String
    ): ResearchTaskDraft {
        val jsonStart = rawText.indexOf('{')
        val jsonEnd = rawText.lastIndexOf('}')
        require(jsonStart >= 0 && jsonEnd > jsonStart) {
            "研究框架格式不正确，未能读取结构化结果"
        }
        val json = JSONObject(rawText.substring(jsonStart, jsonEnd + 1))
        val localDraft = ResearchTaskParser.parse(question)

        val title = json.stringValue("title").ifBlank { localDraft.title }
        val researchObject = json.stringValue("researchObject")
            .ifBlank { localDraft.researchObject }
        val topics = json.stringList("topics").joinToString("、")
            .ifBlank { localDraft.topics }
        val today = LocalDate.now()
        val suggestedTime = if (
            listOf("近期", "最近", "目前", "当前", "最新").any { question.contains(it) }
        ) {
            "最近30天（" + today.minusDays(29) + " 至 " + today + "；系统建议，可修改）"
        } else {
            "最近90天（" + today.minusDays(89) + " 至 " + today + "；系统建议，可修改）"
        }
        val timeRange = json.stringValue("timeRange").ifBlank { suggestedTime }
        val geography = json.stringValue("geographicScope")
            .ifBlank { localDraft.geographicScope }
        val overview = json.stringValue("researchOverview")
            .ifBlank { "未能从检索结果中形成可靠的背景梳理，请核对来源后补充。" }
        val actors = json.stringList("potentialActors").joinToString("\n")
            .ifBlank { "尚未从公开资料确认相关参与者" }
        val questions = json.stringList("coreQuestions")
            .ifEmpty { localDraft.coreQuestions }
        val focus = json.stringValue("researchFocus")
            .ifBlank { "请进一步核实重要主张，并记录来源分歧和证据缺口。" }

        return ResearchTaskDraft(
            title = title,
            originalQuestion = question,
            researchObject = researchObject,
            topics = topics,
            timeRange = timeRange,
            geographicScope = geography,
            coreQuestions = questions,
            researchFocus = focus,
            researchOverview = overview,
            potentialActors = actors,
            sources = sources,
            searchSuggestionsHtml = suggestionsHtml,
            citations = citations
        )
    }

    private fun JSONObject.stringValue(name: String): String {
        val value = optString(name, "").trim()
        return if (value.equals("null", ignoreCase = true)) "" else value
    }

    private fun JSONObject.stringList(name: String): List<String> {
        val array: JSONArray = optJSONArray(name) ?: return emptyList()
        return (0 until array.length())
            .map { array.optString(it).trim() }
            .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            .distinct()
    }
}
