package com.atlasosint.app.research

import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

internal data class RssFeedEntry(
    val title: String,
    val url: String,
    val publishedAt: String?,
    val eventTime: String?,
    val author: String?,
    val publisher: String?,
    val content: String,
    val payload: String
)

object PublicInformationCollector {
    private enum class Kind { RSS, CROSSREF, FEDERAL_REGISTER }

    private data class SourceSpec(
        val id: String,
        val name: String,
        val channel: String,
        val endpoint: String,
        val publisher: String,
        val kind: Kind,
        val workstreams: List<CollectionWorkstream>
    )

    private data class SourceTemplate(
        val id: String,
        val name: String,
        val channel: String,
        val endpoint: String,
        val publisher: String,
        val kind: Kind
    )

    private val feedSources = listOf(
        SourceTemplate(
            "euronews_world", "Euronews 世界新闻 RSS", "新闻媒体 / RSS",
            "https://www.euronews.com/rss?format=mrss&level=theme&name=news",
            "Euronews", Kind.RSS
        ),
        SourceTemplate(
            "dw_english", "Deutsche Welle 英文新闻 RSS", "新闻媒体 / RSS",
            "https://rss.dw.com/rdf/rss-en-all",
            "Deutsche Welle", Kind.RSS
        ),
        SourceTemplate(
            "un_news", "联合国新闻 RSS", "国际组织 / RSS",
            "https://news.un.org/feed/subscribe/en/news/all/rss.xml",
            "United Nations News", Kind.RSS
        )
    )

    internal fun parseRssForTesting(xml: String): List<RssFeedEntry> = parseFeed(xml)

    internal fun selectedSourceIdsForTesting(task: ResearchTask): List<String> =
        selectSources(task).map { it.id }


    private val KEYWORD_ALIASES = mapOf(
        "俄罗斯" to listOf("Russia", "Russian", "Moscow"),
        "乌克兰" to listOf("Ukraine", "Ukrainian", "Kyiv"),
        "中国" to listOf("China", "Chinese", "Beijing"),
        "美国" to listOf("United States", "U.S.", "US", "American", "Washington"),
        "欧盟" to listOf("European Union", "EU", "Brussels"),
        "北约" to listOf("NATO", "North Atlantic Treaty"),
        "联合国" to listOf("United Nations", "UN"),
        "伊朗" to listOf("Iran", "Iranian", "Tehran"),
        "以色列" to listOf("Israel", "Israeli", "Jerusalem"),
        "巴勒斯坦" to listOf("Palestine", "Palestinian", "Gaza"),
        "台湾" to listOf("Taiwan", "Taiwanese"),
        "日本" to listOf("Japan", "Japanese", "Tokyo"),
        "印度" to listOf("India", "Indian", "New Delhi"),
        "巴基斯坦" to listOf("Pakistan", "Pakistani", "Islamabad"),
        "阿富汗" to listOf("Afghanistan", "Afghan", "Kabul"),
        "朝鲜" to listOf("North Korea", "DPRK", "Pyongyang"),
        "韩国" to listOf("South Korea", "Republic of Korea", "Seoul"),
        "缅甸" to listOf("Myanmar", "Burma"),
        "泰国" to listOf("Thailand", "Thai", "Bangkok"),
        "菲律宾" to listOf("Philippines", "Filipino", "Manila"),
        "越南" to listOf("Vietnam", "Vietnamese", "Hanoi"),
        "印度尼西亚" to listOf("Indonesia", "Indonesian", "Jakarta"),
        "澳大利亚" to listOf("Australia", "Australian", "Canberra"),
        "加拿大" to listOf("Canada", "Canadian", "Ottawa"),
        "法国" to listOf("France", "French", "Paris"),
        "德国" to listOf("Germany", "German", "Berlin"),
        "英国" to listOf("United Kingdom", "UK", "Britain", "British", "London"),
        "意大利" to listOf("Italy", "Italian", "Rome"),
        "西班牙" to listOf("Spain", "Spanish", "Madrid"),
        "波兰" to listOf("Poland", "Polish", "Warsaw"),
        "土耳其" to listOf("Turkey", "Türkiye", "Turkish", "Ankara"),
        "沙特阿拉伯" to listOf("Saudi Arabia", "Saudi", "Riyadh"),
        "阿联酋" to listOf("United Arab Emirates", "UAE", "Emirati"),
        "卡塔尔" to listOf("Qatar", "Qatari", "Doha"),
        "叙利亚" to listOf("Syria", "Syrian", "Damascus"),
        "伊拉克" to listOf("Iraq", "Iraqi", "Baghdad"),
        "利比亚" to listOf("Libya", "Libyan", "Tripoli"),
        "苏丹" to listOf("Sudan", "Sudanese", "Khartoum"),
        "埃塞俄比亚" to listOf("Ethiopia", "Ethiopian", "Addis Ababa"),
        "南非" to listOf("South Africa", "South African", "Pretoria"),
        "巴西" to listOf("Brazil", "Brazilian", "Brasilia"),
        "墨西哥" to listOf("Mexico", "Mexican", "Mexico City"),
        "委内瑞拉" to listOf("Venezuela", "Venezuelan", "Caracas"),
        "欧洲" to listOf("Europe", "European"),
        "东亚" to listOf("East Asia"),
        "东南亚" to listOf("Southeast Asia", "ASEAN"),
        "中东" to listOf("Middle East", "MENA"),
        "非洲" to listOf("Africa", "African"),
        "南亚" to listOf("South Asia"),
        "亚太地区" to listOf("Asia-Pacific", "Indo-Pacific"),
        "南海地区" to listOf("South China Sea"),
        "外交" to listOf("diplomacy", "diplomatic", "foreign policy"),
        "外交政策" to listOf("foreign policy", "diplomacy", "diplomatic"),
        "国际关系" to listOf("international relations", "foreign affairs"),
        "军事" to listOf("military", "defense", "defence", "armed forces"),
        "国防" to listOf("military", "defense", "defence"),
        "冲突" to listOf("conflict", "war", "clashes"),
        "安全" to listOf("security", "national security"),
        "经济" to listOf("economy", "economic", "macroeconomic"),
        "贸易" to listOf("trade", "tariff", "export", "import"),
        "能源" to listOf("energy", "oil", "gas", "electricity"),
        "选举" to listOf("election", "electoral", "vote"),
        "科技" to listOf("technology", "tech", "scientific"),
        "气候" to listOf("climate", "emissions", "global warming"),
        "人权" to listOf("human rights", "rights"),
        "制裁" to listOf("sanctions", "sanctioned"),
        "核武器" to listOf("nuclear weapons", "nuclear arms"),
        "事件经过与时间线" to listOf("event timeline", "sequence of events", "developments"),
        "各方公开立场" to listOf("official statements", "public positions", "government statements"),
        "参与者与关系" to listOf("participants", "actors", "relationships"),
        "影响与结果" to listOf("impact", "consequences", "effects")
    )

    internal fun buildQueryForTesting(task: ResearchTask): String =
        buildQuery(task, task.informationCollectionPlan?.workstreams.orEmpty())

    fun collect(task: ResearchTask): CollectionBatchResult {
        val plan = task.informationCollectionPlan
            ?: return CollectionBatchResult(
                emptyList(),
                listOf(CollectionSourceOutcome(
                    "no_plan", "尚未制定第三步计划", "未启动", "",
                    emptyList(), 0, "请先完成并保存第三步信息搜集计划。"
                ))
            )

        val selected = selectSources(task)
        val unsupported = plan.workstreams.filter { stream ->
            selected.none { source -> source.workstreams.any { it.title == stream.title } }
        }.map { stream ->
            CollectionSourceOutcome(
                "manual_${stream.title.hashCode().toUInt().toString(16)}",
                "需要人工访问的原始渠道",
                "未接入自动适配器",
                "",
                listOf(stream.title),
                0,
                "本方向计划中的来源类别暂未配置稳定的免费公开接口。请按第三步列出的原始网站人工核对；不会用无关来源冒充采集结果。"
            )
        }

        if (selected.isEmpty()) return CollectionBatchResult(emptyList(), unsupported)

        val executor = Executors.newFixedThreadPool(minOf(4, selected.size))
        return try {
            val futures = selected.map { source ->
                executor.submit(Callable { collectFromSource(task, source) })
            }
            val outcomes = mutableListOf<CollectionSourceOutcome>()
            val materials = mutableListOf<CollectedMaterial>()
            futures.forEach { future ->
                runCatching { future.get() }.onSuccess { result ->
                    outcomes += result.first
                    materials += result.second
                }.onFailure { error ->
                    outcomes += CollectionSourceOutcome(
                        "worker_error", "采集工作线程", "本地执行", "",
                        emptyList(), 0, error.message ?: "采集线程异常"
                    )
                }
            }
            CollectionBatchResult(
                materials.distinctBy { it.sourceId + "|" + it.originalUrl + "|" + it.contentHash },
                outcomes + unsupported
            )
        } finally {
            executor.shutdownNow()
        }
    }

    private fun selectSources(task: ResearchTask): List<SourceSpec> {
        val plan = task.informationCollectionPlan ?: return emptyList()
        val streamsFor = linkedMapOf<String, MutableList<CollectionWorkstream>>()

        fun add(id: String, stream: CollectionWorkstream) {
            streamsFor.getOrPut(id) { mutableListOf() }.add(stream)
        }

        plan.workstreams.forEach { stream ->
            val instructions = (stream.title + " " + stream.instructions).lowercase(Locale.ROOT)
            val newsRequested = listOf("新闻媒体", "通讯社", "事件经过", "时间线", "新闻报道")
                .any { instructions.contains(it) }
            val internationalRequested = listOf("国际组织公开资料", "国际组织", "联合国")
                .any { instructions.contains(it) }
            val academicRequested = listOf("学术论文", "学术研究", "研究机构", "专业研究", "独立核验", "独立证据")
                .any { instructions.contains(it) }
            val officialDocumentsRequested = listOf("政府公开资料", "法律、司法和监管资料", "法规", "联邦公报")
                .any { instructions.contains(it) }

            if (newsRequested) {
                add("euronews_world", stream)
                add("dw_english", stream)
            }
            if (internationalRequested) add("un_news", stream)
            if (academicRequested) add("crossref", stream)
            if (officialDocumentsRequested && isUnitedStatesScope(task)) add("federal_register", stream)
        }

        val selected = mutableListOf<SourceSpec>()
        feedSources.forEach { template ->
            val matched = streamsFor[template.id].orEmpty().distinctBy { it.title }
            if (matched.isNotEmpty()) selected += SourceSpec(
                template.id, template.name, template.channel, template.endpoint,
                template.publisher, template.kind, matched
            )
        }
        streamsFor["crossref"]?.takeIf { it.isNotEmpty() }?.let { streams ->
            selected += SourceSpec(
                "crossref", "Crossref 学术元数据 API", "学术论文 / 公开 API",
                "https://api.crossref.org/works", "Crossref", Kind.CROSSREF,
                streams.distinctBy { it.title }
            )
        }
        streamsFor["federal_register"]?.takeIf { it.isNotEmpty() }?.let { streams ->
            selected += SourceSpec(
                "federal_register", "美国 Federal Register API", "美国政府文件 / 公开 API",
                "https://www.federalregister.gov/api/v1/documents.json",
                "Office of the Federal Register", Kind.FEDERAL_REGISTER,
                streams.distinctBy { it.title }
            )
        }
        return selected
    }

    private fun collectFromSource(
        task: ResearchTask,
        source: SourceSpec
    ): Pair<CollectionSourceOutcome, List<CollectedMaterial>> {
        val query = buildQuery(task, source.workstreams)
        return try {
            val items = when (source.kind) {
                Kind.RSS -> {
                    val xml = requestText(source.endpoint)
                    parseFeed(xml).filter { isRelevant(task, source.workstreams, it.title + " " + it.content) }
                        .take(8)
                        .map { item ->
                            material(
                                task, source, source.workstreams,
                                query.ifBlank { "RSS 最新条目，按研究对象与主题筛选" },
                                item.url, item.title, item.publisher ?: source.publisher,
                                item.publishedAt, item.eventTime, item.author,
                                item.content, item.payload, System.currentTimeMillis()
                            )
                        }
                }
                Kind.CROSSREF -> collectCrossref(task, source, query)
                Kind.FEDERAL_REGISTER -> collectFederalRegister(task, source, query)
            }
            val message = if (items.isEmpty()) {
                "接口访问成功，但没有找到符合本任务关键词的资料；不会保存无关条目。"
            } else {
                "完成：取得 ${items.size} 条原始记录。"
            }
            CollectionSourceOutcome(
                source.id, source.name, source.channel, source.endpoint,
                source.workstreams.map { it.title }, items.size, message
            ) to items
        } catch (error: Exception) {
            CollectionSourceOutcome(
                source.id, source.name, source.channel, source.endpoint,
                source.workstreams.map { it.title }, 0,
                "该渠道采集失败：${error.message ?: error.javaClass.simpleName}。其他渠道继续独立执行。"
            ) to emptyList()
        }
    }

    private fun collectCrossref(
        task: ResearchTask,
        source: SourceSpec,
        query: String
    ): List<CollectedMaterial> {
        val requestUrl = source.endpoint +
            "?rows=8&select=DOI,title,URL,publisher,author,abstract,published,published-online,published-print,issued,type&query=" +
            encode(query)
        val payload = JSONObject(requestText(requestUrl))
        val records = payload.optJSONObject("message")?.optJSONArray("items") ?: JSONArray()
        return (0 until records.length()).mapNotNull { index ->
            val record = records.optJSONObject(index) ?: return@mapNotNull null
            val title = record.optJSONArray("title")?.optString(0)?.trim().orEmpty()
            val originalUrl = record.optString("URL").takeIf { it.startsWith("http") }
                ?: record.optString("DOI").takeIf { it.isNotBlank() }?.let { "https://doi.org/$it" }
            if (title.isBlank() || originalUrl.isNullOrBlank()) return@mapNotNull null
            val authors = record.optJSONArray("author")?.let { array ->
                (0 until array.length()).mapNotNull { authorIndex ->
                    array.optJSONObject(authorIndex)?.let { author ->
                        listOf(author.optString("given"), author.optString("family"))
                            .filter { it.isNotBlank() }.joinToString(" ")
                            .takeIf { it.isNotBlank() }
                    }
                }.joinToString("; ").takeIf { it.isNotBlank() }
            }
            val abstractText = record.optString("abstract").trim()
            val content = abstractText.ifBlank {
                "Crossref 原始记录未提供摘要。已保存该条目的原始书目元数据；请打开 DOI 或出版者链接查看全文。"
            }
            material(
                task, source, source.workstreams, query, originalUrl, title,
                record.optString("publisher").ifBlank { "Crossref 登记元数据" },
                dateFromCrossref(record), null, authors, content,
                record.toString(), System.currentTimeMillis(), requestUrl
            )
        }
    }

    private fun collectFederalRegister(
        task: ResearchTask,
        source: SourceSpec,
        query: String
    ): List<CollectedMaterial> {
        val requestUrl = source.endpoint +
            "?per_page=8&order=newest&conditions%5Bterm%5D=" + encode(query)
        val payload = JSONObject(requestText(requestUrl))
        val records = payload.optJSONArray("results") ?: JSONArray()
        return (0 until records.length()).mapNotNull { index ->
            val record = records.optJSONObject(index) ?: return@mapNotNull null
            val title = record.optString("title").trim()
            val originalUrl = record.optString("html_url").takeIf { it.startsWith("http") }
            if (title.isBlank() || originalUrl.isNullOrBlank()) return@mapNotNull null
            val agencies = record.optJSONArray("agencies")?.let { array ->
                (0 until array.length()).mapNotNull { agencyIndex ->
                    array.optJSONObject(agencyIndex)?.optString("name")?.takeIf { it.isNotBlank() }
                }.joinToString("; ").takeIf { it.isNotBlank() }
            }
            val abstractText = record.optString("abstract").trim()
            material(
                task, source, source.workstreams, query, originalUrl, title,
                agencies ?: "Office of the Federal Register",
                record.optString("publication_date").takeIf { it.isNotBlank() },
                null, null,
                abstractText.ifBlank {
                    "Federal Register 原始记录未提供摘要；已保留 API 返回的完整 JSON 记录。"
                },
                record.toString(), System.currentTimeMillis(), requestUrl
            )
        }
    }

    private fun material(
        task: ResearchTask,
        source: SourceSpec,
        workstreams: List<CollectionWorkstream>,
        query: String,
        originalUrl: String,
        title: String,
        publisher: String,
        publishedAt: String?,
        eventTime: String?,
        author: String?,
        rawContent: String,
        rawPayload: String,
        collectedAt: Long,
        endpoint: String = source.endpoint
    ): CollectedMaterial {
        val hashInput = source.id + "\n" + originalUrl + "\n" + rawPayload
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(hashInput.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return CollectedMaterial(
            id = UUID.randomUUID().toString(),
            taskId = task.id,
            relatedWorkstreams = workstreams.map { it.title }.distinct(),
            relatedQuestions = workstreams.flatMap { it.relatedQuestions }.distinct(),
            queryUsed = query,
            sourceId = source.id,
            sourceName = source.name,
            channel = source.channel,
            sourceEndpoint = endpoint,
            originalUrl = originalUrl,
            title = title,
            publisher = publisher.ifBlank { source.publisher },
            publishedAt = publishedAt,
            eventTime = eventTime,
            author = author,
            rawContent = rawContent,
            rawPayload = rawPayload,
            collectedAt = collectedAt,
            contentHash = digest
        )
    }

    private fun parseFeed(xml: String): List<RssFeedEntry> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isXIncludeAware = false
            isExpandEntityReferences = false
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            setFeature("http://xml.org/sax/features/external-general-entities", false)
            setFeature("http://xml.org/sax/features/external-parameter-entities", false)
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        }
        val document = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
        val nodes = document.getElementsByTagName("*")
        val itemElements = (0 until nodes.length).mapNotNull { index ->
            val node = nodes.item(index)
            val name = localName(node).lowercase(Locale.ROOT)
            if (node is Element && (name == "item" || name == "entry")) node else null
        }
        return itemElements.mapNotNull { item ->
            val title = childText(item, "title").orEmpty()
            val link = feedLink(item)
            if (title.isBlank() || !link.startsWith("http")) return@mapNotNull null
            RssFeedEntry(
                title = title,
                url = link,
                publishedAt = childText(item, "pubdate", "published", "updated", "date"),
                eventTime = childText(item, "eventdate", "event_time", "eventtime", "occurred_at", "occurredat"),
                author = childText(item, "creator", "author"),
                publisher = childText(item, "source", "publisher"),
                content = childText(item, "encoded", "description", "summary", "content", "abstract").orEmpty(),
                payload = serialize(item)
            )
        }
    }

    private fun feedLink(item: Element): String {
        val children = item.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            if (node is Element && localName(node).equals("link", ignoreCase = true)) {
                val href = node.getAttribute("href").trim()
                if (href.startsWith("http")) return href
                val value = node.textContent?.trim().orEmpty()
                if (value.startsWith("http")) return value
            }
        }
        return ""
    }

    private fun childText(item: Element, vararg names: String): String? {
        val accepted = names.toSet()
        val children = item.childNodes
        for (index in 0 until children.length) {
            val node = children.item(index)
            if (node is Element && accepted.contains(localName(node).lowercase(Locale.ROOT))) {
                val text = node.textContent?.trim().orEmpty()
                if (text.isNotBlank()) return text
                val descendants = node.getElementsByTagName("*")
                if (descendants.length > 0) {
                    val nested = descendants.item(0).textContent?.trim().orEmpty()
                    if (nested.isNotBlank()) return nested
                }
            }
        }
        return null
    }

    private fun serialize(node: Node): String = runCatching {
        val transformerFactory = TransformerFactory.newInstance()
        runCatching { transformerFactory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
        runCatching { transformerFactory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalStylesheet", "") }
        val transformer = transformerFactory.newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }
        val writer = StringWriter()
        transformer.transform(DOMSource(node), StreamResult(writer))
        writer.toString()
    }.getOrDefault(node.textContent.orEmpty())

    private fun localName(node: Node): String =
        node.localName ?: node.nodeName.substringAfter(':')

    private fun dateFromCrossref(record: JSONObject): String? {
        listOf("published-online", "published-print", "published", "issued").forEach { name ->
            val parts = record.optJSONObject(name)
                ?.optJSONArray("date-parts")
                ?.optJSONArray(0)
            if (parts != null && parts.length() >= 1) {
                val year = parts.optInt(0)
                val month = if (parts.length() > 1) parts.optInt(1) else 0
                val day = if (parts.length() > 2) parts.optInt(2) else 0
                if (year > 0) {
                    return when {
                        day > 0 && month > 0 -> "%04d-%02d-%02d".format(year, month, day)
                        month > 0 -> "%04d-%02d".format(year, month)
                        else -> year.toString()
                    }
                }
            }
        }
        return null
    }

    private fun requestText(address: String): String {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 18_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.4 (Android public-source research)")
            setRequestProperty(
                "Accept",
                "application/rss+xml, application/atom+xml, application/xml, application/json, text/xml;q=0.9, */*;q=0.5"
            )
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val output = ByteArrayOutputStream()
            connection.inputStream.use { stream ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > 1_500_000) throw IllegalStateException("响应超过 1.5 MB 限制")
                    output.write(buffer, 0, read)
                }
            }
            return output.toString(Charsets.UTF_8.name())
        } finally {
            connection.disconnect()
        }
    }

    private fun buildQuery(task: ResearchTask, workstreams: List<CollectionWorkstream>): String {
        val candidates = listOf(task.researchObject, task.topics, task.geographicScope)
            .flatMap { it.split(Regex("[、，,；;：:（）()\\s]+")) }
            .map { it.trim() }
            .filter {
                it.length >= 2 && !it.contains("待明确") && !it.contains("待确认") &&
                    it !in GENERIC_TERMS
            }
        val expanded = candidates.flatMap { listOf(it) + KEYWORD_ALIASES[it].orEmpty() }
            .plus(workstreams.firstOrNull()?.title.orEmpty())
            .filter { it.isNotBlank() }
            .distinct()
        return expanded.take(8).joinToString(" ").take(180)
    }

    private fun isRelevant(
        task: ResearchTask,
        workstreams: List<CollectionWorkstream>,
        text: String
    ): Boolean {
        val terms = mutableListOf<String>()
        terms += task.researchObject.split(Regex("[、，,；;：:（）()\\s]+"))
        terms += task.topics.split(Regex("[、，,；;：:（）()\\s]+"))
        terms += task.geographicScope.split(Regex("[、，,；;：:（）()\\s]+"))
        workstreams.flatMap { it.relatedQuestions }.forEach { question ->
            terms += question.split(Regex("[、，,；;：:（）()\\s]+"))
        }
        val expanded = terms.flatMap { term -> listOf(term) + KEYWORD_ALIASES[term].orEmpty() }
            .map { it.trim() }
            .filter { it.length >= 2 && !it.contains("待明确") && !it.contains("待确认") && it !in GENERIC_TERMS }
            .distinct()
            .take(30)
        if (expanded.isEmpty()) return true
        return expanded.any { text.contains(it, ignoreCase = true) }
    }

    private fun isUnitedStatesScope(task: ResearchTask): Boolean {
        val combined = "${task.researchObject} ${task.geographicScope} ${task.originalQuestion}"
        return listOf("美国", "美国联邦", "United States", "U.S.", "USA")
            .any { combined.contains(it, ignoreCase = true) }
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private val GENERIC_TERMS = setOf(
        "全球", "近期", "最近", "目前", "当前", "事件", "变化", "活动", "结果", "影响",
        "参与者", "相关方", "组织", "机构", "国家", "政策", "待明确", "待确认", "核心问题", "研究对象", "研究主题", "相关地区", "相关国家", "时间范围", "地理范围"
    )
}
