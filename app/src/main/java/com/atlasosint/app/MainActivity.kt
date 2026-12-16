package com.atlasosint.app

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Html
import android.util.Xml
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.IOException
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import org.xmlpull.v1.XmlPullParser

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val articleProcessingExecutor = Executors.newSingleThreadExecutor()
    private val reclassificationExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var statusView: TextView
    private lateinit var contentContainer: LinearLayout
    private lateinit var archiveDb: NewsArchiveDbHelper
    @Volatile private var appIsForeground = false
    @Volatile private var refreshStoppedAfterNew = false
    private val refreshInProgress = java.util.concurrent.atomic.AtomicBoolean(false)
    private val refreshCoordinator = Executors.newSingleThreadExecutor()
    private val feedExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_FEEDS)
    private val linkValidationExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_LINK_CHECKS)
    private val articleLinkCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Boolean>>()
    private val activeFeedConnections =
        java.util.concurrent.ConcurrentHashMap.newKeySet<HttpsURLConnection>()
    private var categoryCounts: Map<String, Int> = emptyMap()
    private var selectedCategory: String? = null
    private var categoryOffset = 0
    private var categoryLoading = false
    private var loadMoreView: TextView? = null
    private val categoryOrder = listOf(
        "政治", "军事与安全", "司法", "国际关系", "经济与金融",
        "科技与产业", "社会与民生", "历史", "历史争议事件",
        "环境与气候", "健康与医学", "教育、文化与体育",
        "能源与资源", "灾害与事故", "宗教与社会"
    )

    private val autoRefreshRunnable = object : Runnable {
        override fun run() {
            if (appIsForeground && !isFinishing && !isDestroyed) {
                loadNewsFeeds()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        archiveDb = NewsArchiveDbHelper(this)
        LegacyAiModelCleanup.remove(filesDir)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }

        // Keep only concise technical guidance above the category list.
        root.addView(TextView(this).apply {
            text = "分类说明：每篇报道可匹配一个或多个类别；每个类别都必须有标题内容依据。\n更新机制：发现新报道后停止检查；没有新报道时继续检查；报道保存在本机。"
            textSize = 13f
            setTextColor(Color.rgb(85, 98, 115))
            setPadding(0, 0, 0, 8)
        })

        statusView = TextView(this).apply {
            text = "正在加载本地新闻索引…"
            textSize = 14f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(0, 0, 0, 10)
        }
        root.addView(statusView)

        contentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scrollView = ScrollView(this).apply { addView(contentContainer) }
        root.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        // Render cached categories on the first frame; keep database and network work off the UI thread.
        categoryCounts = readCachedCategoryCounts()
        renderCurrentScreen()
    }

    override fun onStart() {
        super.onStart()
        appIsForeground = true
        refreshStoppedAfterNew = false
        NewsRefreshScheduler.cancel(this)

        // Load the existing local category index first. Network refresh and
        // archive reclassification must never gate the first category render.
        executor.execute {
            val counts = archiveDb.getCategoryCounts()
            cacheCategoryCounts(counts)
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                categoryCounts = counts
                statusView.text = if (counts.isEmpty()) {
                    "本机暂无已分类报道；正在后台更新新闻。"
                } else {
                    "本机类别已加载；新闻源正在后台更新。"
                }
                renderCurrentScreen()
            }
        }

        // Reclassification is maintenance work; run it independently and
        // refresh the category counts only after the local index is visible.
        reclassificationExecutor.execute {
            reclassifyArchive()
            val counts = archiveDb.getCategoryCounts()
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                if (counts != categoryCounts) {
                    categoryCounts = counts
                    renderCurrentScreen()
                }
                if (counts.isNotEmpty()) {
                    statusView.text = "本地类别已显示；规则分类后台校准完成。"
                }
            }
        }

        loadNewsFeeds()
        mainHandler.removeCallbacks(autoRefreshRunnable)
    }

    override fun onStop() {
        appIsForeground = false
        mainHandler.removeCallbacks(autoRefreshRunnable)
        if (!refreshStoppedAfterNew) NewsRefreshScheduler.schedule(this)
        activeFeedConnections.forEach { connection -> connection.disconnect() }
        super.onStop()
    }

    private fun loadNewsFeeds() {
        if (!appIsForeground || !refreshInProgress.compareAndSet(false, true)) return
        if (categoryCounts.isEmpty()) {
            statusView.text = "本机类别读取中；新闻源正在后台检查…"
        } else {
            statusView.text = "本机类别已显示；正在后台检查新闻更新…"
        }

        // Network waits run independently from database/UI work. A bounded pool
        // fetches subscriptions concurrently without creating one thread per feed.
        refreshCoordinator.execute {
            var inserted = 0
            try {
                var received = 0
                fetchAllNewsArticles { batch, completed, sourceTotal, failed ->
                    if (!appIsForeground) return@fetchAllNewsArticles
                    received += batch.size
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground) return@post
                        statusView.text = "后台检查：已完成 $completed/$sourceTotal 个新闻源，获取 $received 条报道，失败 $failed 个…"
                    }
                    if (batch.isNotEmpty()) {
                        inserted += articleProcessingExecutor.submit<Int> {
                            processFetchedArticles(batch, finishRefresh = false)
                        }.get()
                    }
                }
                if (!appIsForeground) return@execute
                if (inserted == 0) {
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground) return@post
                        statusView.text = "本轮没有发现新报道；继续检查。"
                    }
                    mainHandler.removeCallbacks(autoRefreshRunnable)
                    mainHandler.post(autoRefreshRunnable)
                } else {
                    refreshStoppedAfterNew = true
                    mainHandler.removeCallbacks(autoRefreshRunnable)
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground) return@post
                        statusView.text = "发现并保存 $inserted 条新报道；自动检查已停止。"
                    }
                }
            } catch (error: Exception) {
                showRefreshFailure(error)
                if (inserted > 0) {
                    refreshStoppedAfterNew = true
                    mainHandler.removeCallbacks(autoRefreshRunnable)
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground) return@post
                        statusView.text = "本轮已保存 $inserted 条新报道；自动检查已停止。"
                    }
                }
            } finally {
                // Always release the single-flight gate, including lifecycle cancellation.
                refreshInProgress.set(false)
            }
        }
    }

    private fun processFetchedArticles(articles: List<NewsFeedArticle>, finishRefresh: Boolean = true): Int {
        try {
            if (!appIsForeground) return 0
            val knownLinks = archiveDb.getKnownArticleLinks(articles.map { it.link })
            val candidates = articles.filterNot { it.link in knownLinks }
            // Persist feed-validated articles immediately; reachability checks run after titles are visible.
            val newArticles = candidates
            val knownCategories = archiveDb.getCategoryCounts().keys
            val classifiedArticles = newArticles.map { article ->
                article.copy(
                    categories = classifyArticle(
                        article.title, article.summary, knownCategories, article.content
                    )
                )
            }
            if (!appIsForeground) return 0
            val insertedCount = archiveDb.saveArticles(classifiedArticles.map { article ->
                ArchivedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    categories = article.categories,
                    classificationVersion = RULE_CLASSIFICATION_VERSION,
                    content = article.content,
                    publisher = article.publisher
                )
            })
            classifiedArticles.forEach { article ->
                archiveDb.saveImpactRating(
                    article.link,
                    NewsEventRating.classify(article.title, article.summary, article.content)
                )
            }
            val counts = archiveDb.getCategoryCounts()
            val totalArchived = archiveDb.getTotalArticleCount()
            cacheCategoryCounts(counts)
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                val updatedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                categoryCounts = counts
                statusView.text =
                    "本批次实际新增 ${insertedCount} 条；本机累计保存 ${totalArchived} 条（${updatedAt}）。"
                renderCurrentScreen()
            }
            return insertedCount

        } catch (error: Exception) {
            showRefreshFailure(error)
            throw error
        } finally {
            if (finishRefresh) refreshInProgress.set(false)
        }
    }

    private fun showRefreshFailure(error: Exception) {
        if (!appIsForeground) return
        mainHandler.post {
            if (isFinishing || isDestroyed || !appIsForeground) return@post
            statusView.text = "本次更新失败：${error.message ?: "未知错误"}。本机历史报道仍保留。"
        }
    }
    private fun reclassifyArchive() {
        if (!appIsForeground) return
        val version = RULE_CLASSIFICATION_VERSION
        while (appIsForeground) {
            val batch = archiveDb.getArticlesForReclassification(50, version)
            if (batch.isEmpty()) break
            val knownCategories = archiveDb.getCategoryCounts().keys
            val updated = mutableListOf<ArchivedArticle>()
            for (article in batch) {
                if (!appIsForeground) break
                updated += article.copy(
                    categories = classifyArticle(article.title, article.summary, knownCategories, article.content),
                    classificationVersion = version
                )
            }
            if (updated.isEmpty()) break
            archiveDb.saveArticles(updated)
            if (updated.size < batch.size) break
        }
    }

    private fun readCachedCategoryCounts(): Map<String, Int> {
        val snapshot = getSharedPreferences(CATEGORY_CACHE_PREFS, MODE_PRIVATE)
            .getString(CATEGORY_CACHE_KEY, null)
            ?: return categoryOrder.associateWith { 0 }
        val cached = snapshot.lineSequence().mapNotNull { line ->
            val separator = line.indexOf('\t')
            if (separator <= 0) null else {
                val name = line.substring(0, separator)
                val count = line.substring(separator + 1).toIntOrNull()
                if (name.isBlank() || count == null || count < 0) null else name to count
            }
        }.toMap()
        return if (cached.isEmpty()) categoryOrder.associateWith { 0 } else cached
    }

    private fun cacheCategoryCounts(counts: Map<String, Int>) {
        val snapshot = counts.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        getSharedPreferences(CATEGORY_CACHE_PREFS, MODE_PRIVATE).edit()
            .putString(CATEGORY_CACHE_KEY, snapshot)
            .apply()
    }
    private fun renderCurrentScreen() {
        contentContainer.removeAllViews()
        val category = selectedCategory
        if (category == null) renderCategoryHome() else renderCategoryArticles(category)
    }

    private fun renderCategoryHome() {
        contentContainer.addView(TextView(this).apply {
            text = "新闻类别"; textSize = 21f
            setTextColor(Color.rgb(28, 72, 125))
            setPadding(0, 8, 0, 12)
        })
        val orderedCategories = (categoryOrder + categoryCounts.keys.filterNot { it in categoryOrder }).sortedWith(
            compareBy<String> {
                val index = categoryOrder.indexOf(it)
                if (index < 0) Int.MAX_VALUE else index
            }.thenBy { it }
        )
        orderedCategories.forEach { category ->
            val count = categoryCounts[category] ?: 0
            contentContainer.addView(TextView(this).apply {
                text = "$category     $count 篇报道   ›"; textSize = 18f
                setTextColor(categoryColor(category))
                setPadding(14, 18, 14, 18); isClickable = true
                setOnClickListener { selectedCategory = category; renderCurrentScreen() }
            })
            contentContainer.addView(TextView(this).apply { text = "────────────────────────"; textSize = 10f })
        }
    }

    private fun renderCategoryArticles(category: String) {
        categoryOffset = 0
        categoryLoading = false
        loadMoreView = null
        contentContainer.addView(TextView(this).apply {
            text = "‹ 返回全部类别"; textSize = 16f
            setTextColor(Color.rgb(30, 112, 170))
            setPadding(0, 8, 0, 18); isClickable = true
            setOnClickListener { selectedCategory = null; renderCurrentScreen() }
        })
        contentContainer.addView(TextView(this).apply {
            text = category; textSize = 22f
            setTextColor(categoryColor(category))
            setPadding(0, 0, 0, 6)
        })
        val count = categoryCounts[category] ?: 0
        contentContainer.addView(TextView(this).apply {
            text = "本机已保存 $count 篇报道"; textSize = 13f
            setTextColor(Color.rgb(104, 116, 130))
            setPadding(0, 0, 0, 12)
        })
        val loadingView = TextView(this).apply {
            text = "正在读取本地归档…"; textSize = 14f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(0, 18, 0, 18)
        }
        contentContainer.addView(loadingView)
        loadCategoryPage(category, 0, loadingView)
    }

    private fun loadCategoryPage(category: String, offset: Int, loadingView: TextView?) {
        if (categoryLoading) return
        categoryLoading = true

        // First render the locally archived page. Link checks run only after
        // the titles are visible and can never hold the category screen blank.
        executor.execute {
            val matches = archiveDb.getArticlesByCategory(category, CATEGORY_PAGE_SIZE, offset).map { article ->
                val rating = article.impactRating ?: NewsEventRating.classify(
                    article.title, article.summary, article.content
                ).also { archiveDb.saveImpactRating(article.link, it) }
                article.copy(impactRating = rating)
            }
            mainHandler.post {
                categoryLoading = false
                if (isFinishing || isDestroyed || !appIsForeground || selectedCategory != category) return@post
                loadingView?.let { contentContainer.removeView(it) }
                loadMoreView?.let { contentContainer.removeView(it) }
                loadMoreView = null

                if (matches.isEmpty()) {
                    contentContainer.addView(TextView(this).apply {
                        text = if (offset == 0) "目前没有归入此类别的报道。" else "没有更多报道。"
                        textSize = 15f
                        setPadding(0, 18, 0, 18)
                    })
                    return@post
                }

                matches.forEachIndexed { index, article ->
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 14, 0, 14)
                        isClickable = true
                        setOnClickListener { openArticleInBrowser(article.link) }
                        tag = article.link
                    }
                    val titleLine = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                    }
                    titleLine.addView(TextView(this).apply {
                        text = "${offset + index + 1}. ${article.title}"
                        textSize = 17f
                        setTextColor(Color.rgb(35, 91, 145))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    article.impactRating?.let { rating ->
                        titleLine.addView(TextView(this).apply {
                            text = "${rating.label}影响"
                            textSize = 12f
                            setTextColor(impactRatingColor(rating.level))
                            setPadding(8, 3, 0, 0)
                            isClickable = true
                            contentDescription = "实际影响等级${rating.level}级，点击查看判断依据"
                            setOnClickListener { showImpactRatingDetails(rating) }
                        })
                    }
                    row.addView(titleLine)
                    row.addView(TextView(this).apply {
                        text = "发布时间：${NewsPublicationTime.display(article.publishedAt)}"
                        textSize = 12f
                        setTextColor(Color.rgb(119, 128, 140))
                        setPadding(0, 5, 0, 0)
                    })
                    if (article.summary.isNotBlank()) {
                        row.addView(TextView(this).apply {
                            text = article.summary; textSize = 13f
                            setTextColor(Color.rgb(75, 86, 101))
                            setPadding(0, 7, 0, 0)
                        })
                    }
                    contentContainer.addView(row)
                    contentContainer.addView(TextView(this).apply {
                        text = "────────────────────────"; textSize = 10f
                    })
                }

                categoryOffset = offset + matches.size
                if (matches.size == CATEGORY_PAGE_SIZE) {
                    loadMoreView = TextView(this).apply {
                        text = "加载更多历史报道"; textSize = 15f
                        setPadding(0, 18, 0, 24); isClickable = true
                        setOnClickListener { loadCategoryPage(category, categoryOffset, null) }
                    }
                    loadMoreView?.let { contentContainer.addView(it) }
                }
            }

            // Validate links in the background after the page has been rendered.
            linkValidationExecutor.execute {
                val unavailableLinks = matches
                    .filterNot { isArticleLinkReachable(it.link) }
                    .map { it.link }
                if (unavailableLinks.isEmpty() || !appIsForeground) return@execute

                executor.execute {
                    archiveDb.deleteArticlesByLinks(unavailableLinks)
                    val refreshedCounts = archiveDb.getCategoryCounts()
                    cacheCategoryCounts(refreshedCounts)
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground || selectedCategory != category) return@post
                        categoryCounts = refreshedCounts
                        // Reload the same page from the updated local archive.
                        renderCategoryArticles(category)
                    }
                }
            }
        }
    }

    private fun showImpactRatingDetails(rating: ArticleImpactRating) {
        AlertDialog.Builder(this)
            .setTitle("实际影响评级：${rating.label}（${rating.level}/5）")
            .setMessage("${rating.rationale}\n\n识别依据：${rating.evidence}")
            .setPositiveButton("关闭", null)
            .show()
    }

    private fun impactRatingColor(level: Int): Int = when (level) {
        5 -> Color.rgb(183, 28, 28)
        4 -> Color.rgb(198, 83, 0)
        3 -> Color.rgb(156, 111, 0)
        2 -> Color.rgb(90, 100, 112)
        else -> Color.rgb(120, 128, 138)
    }

    private fun isArticleLinkReachable(link: String): Boolean {
        val now = System.currentTimeMillis()
        articleLinkCache[link]?.let { cached ->
            if (now - cached.first < LINK_CHECK_CACHE_MS) return cached.second
        }
        val reachable = ArticleLinkAvailability.isReachable(link)
        articleLinkCache[link] = now to reachable
        return reachable
    }

    private fun openArticleInBrowser(articleLink: String) {
        val uri = Uri.parse(articleLink)
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val isVoAHost = host == "voachinese.com" || host.endsWith(".voachinese.com")
        val isBbcHost = (host == "bbc.com" || host.endsWith(".bbc.com") ||
            host == "bbc.co.uk" || host.endsWith(".bbc.co.uk")) &&
            uri.path.orEmpty().startsWith("/zhongwen/")
        val isDwChineseHost = (host == "dw.com" || host.endsWith(".dw.com")) &&
            uri.path.orEmpty().startsWith("/zh/")
        val isCnaHost = (host == "cna.com.tw" || host.endsWith(".cna.com.tw")) &&
            uri.path.orEmpty().startsWith("/news/")
        val isFocusTaiwanHost = (host == "focustaiwan.tw" || host.endsWith(".focustaiwan.tw")) &&
            uri.path.orEmpty().let { it.isNotBlank() && it != "/" }
        val isXinhuaHost = (host == "news.cn" || host.endsWith(".news.cn")) &&
            Regex("^/\\d{8}/[A-Za-z0-9_-]+/c\\.html$").matches(uri.path.orEmpty())
        val isCctvHost = (host == "news.cctv.com" || host.endsWith(".news.cctv.com")) &&
            uri.path.orEmpty().startsWith("/")
        val isGoogleNewsHost = host == "news.google.com" &&
            uri.path.orEmpty().startsWith("/rss/articles/")
        if (uri.scheme != "https" ||
            (!isVoAHost && !isBbcHost && !isDwChineseHost && !isCnaHost && !isFocusTaiwanHost && !isXinhuaHost && !isCctvHost && !isGoogleNewsHost)) {
            Toast.makeText(this, "报道链接无效，已阻止打开。", Toast.LENGTH_SHORT).show()
            return
        }

        val browserIntent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            startActivity(browserIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "手机上没有可打开此网页的浏览器。", Toast.LENGTH_LONG).show()
        }
    }

    private fun fetchAllNewsArticles(
        onFeedCompleted: (List<NewsFeedArticle>, Int, Int, Int) -> Unit
    ) {
        // Fetch every configured source path concurrently and publish each completed source immediately.
        val fetchTasks = buildList<() -> List<NewsFeedArticle>> {
            NewsRssFeeds.all.forEach { feed -> add { fetchSingleNewsFeed(feed) } }
            ChosunChineseSectionFeeds.all.forEach { source -> add { fetchChosunSection(source) } }
            GeneratedNewsSectionFeeds.all.forEach { source -> add { fetchGeneratedSection(source) } }
        }
        val completion = java.util.concurrent.ExecutorCompletionService<List<NewsFeedArticle>>(feedExecutor)
        fetchTasks.forEach { task ->
            completion.submit(java.util.concurrent.Callable<List<NewsFeedArticle>> { task.invoke() })
        }

        var completed = 0
        var failed = 0
        var received = 0
        val seenLinks = HashSet<String>()
        repeat(fetchTasks.size) {
            if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            try {
                val articles = completion.take().get()
                val fresh = articles.filter { seenLinks.add(it.link) }
                received += fresh.size
                completed++
                onFeedCompleted(fresh, completed, fetchTasks.size, failed)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw interrupted
            } catch (_: Exception) {
                completed++
                failed++
                onFeedCompleted(emptyList(), completed, fetchTasks.size, failed)
            }
        }
        if (failed > 0) {
            throw IOException("部分新闻来源采集失败（失败 " + failed + "/" + fetchTasks.size + " 个）；稍后重试，不能将其视为无新报道。")
        }
    }

    private fun fetchChosunSection(source: ChosunSectionSource): List<NewsFeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.20.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        activeFeedConnections.add(connection)
        try {
            if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("朝鲜日报中文网 " + source.sectionName + " 页面 HTTP " + code)
            val articles = connection.inputStream.use { input ->
                ChosunChineseSectionFeeds.parse(input, source.listingUrl, source.sectionName)
            }.map { article ->
                NewsFeedArticle(article.title, article.link, article.publishedAt, article.summary, content = article.summary, publisher = article.publisher)
            }
            if (articles.isEmpty()) throw IOException("朝鲜日报中文网 " + source.sectionName + " 栏目没有有效文章")
            return articles
        } finally {
            activeFeedConnections.remove(connection)
            connection.disconnect()
        }
    }

    private fun fetchGeneratedSection(source: GeneratedNewsSectionSource): List<NewsFeedArticle> {
        val connection = (URL(source.listingUrl).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.20.0")
            setRequestProperty("Accept", "text/html,application/xhtml+xml")
        }
        activeFeedConnections.add(connection)
        try {
            if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            val code = connection.responseCode
            if (code !in 200..299) throw IOException(source.publisher + " 栏目页面 HTTP " + code)
            val articles = connection.inputStream.use { input ->
                GeneratedNewsSectionFeeds.parse(input, source.listingUrl, source)
            }.map { article ->
                NewsFeedArticle(article.title, article.link, article.publishedAt, article.summary, content = article.summary, publisher = article.publisher)
            }
            if (articles.isEmpty()) throw IOException(source.publisher + " 页面没有解析到有效报道")
            return articles
        } finally {
            activeFeedConnections.remove(connection)
            connection.disconnect()
        }
    }

    private fun fetchSingleNewsFeed(feed: NewsRssFeed): List<NewsFeedArticle> {
        val connection = (URL(feed.url).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "ATLAS-OSINT-Android/0.20.0")
            setRequestProperty("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml")
        }
        activeFeedConnections.add(connection)
        try {
            if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            val responseCode = connection.responseCode
            if (responseCode !in 200..299) throw IOException(feed.sourceName + " RSS 返回 HTTP " + responseCode)
            return connection.inputStream.use { parseFeed(it, feed) }
        } finally {
            activeFeedConnections.remove(connection)
            connection.disconnect()
        }
    }
    private fun parseFeed(input: java.io.InputStream, feed: NewsRssFeed): List<NewsFeedArticle> {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(input, null)
        }
        val articles = mutableListOf<NewsFeedArticle>()
        var insideEntry = false
        var title = ""
        var link = ""
        var publishedAt = ""
        var summary = ""
        var content = ""
        var sourceUrl = ""

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (tag == "item" || tag == "entry") {
                        insideEntry = true
                        title = ""
                        link = ""
                        publishedAt = ""
                        summary = ""
                        content = ""
                        sourceUrl = ""
                    } else if (insideEntry) {
                        when (tag) {
                            "title" -> title = parser.nextText().trim()
                            "source" -> {
                                sourceUrl = parser.getAttributeValue(null, "url").orEmpty()
                                parser.nextText()
                            }
                            "link" -> {
                                link = parser.getAttributeValue(null, "href")
                                    ?: parser.nextText().trim()
                            }
                            "pubdate", "published", "updated" ->
                                publishedAt = parser.nextText().trim()
                            "description", "summary", "content", "encoded" -> {
                                val value = parser.nextText().trim()
                                if (value.isNotBlank()) {
                                    val plainBody = cleanArticleBody(value)
                                    if (plainBody.length > content.length) content = plainBody
                                    val plainSummary = cleanFeedText(value)
                                    if (plainSummary.length > summary.length) summary = plainSummary
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.substringAfter(':').lowercase()
                    if (insideEntry && (tag == "item" || tag == "entry")) {
                        val canonicalLink = feed.canonicalizeArticleLink(link)
                        if (title.isNotBlank() && feed.acceptsArticleLink(canonicalLink, sourceUrl)) {
                            articles.add(NewsFeedArticle(title, canonicalLink, NewsPublicationTime.normalize(publishedAt), summary, content = content, publisher = feed.sourceName))
                        }
                        insideEntry = false
                    }
                }
            }
        }

        if (articles.isEmpty()) {
            throw IOException("RSS 中没有解析到有效新闻条目")
        }
        return articles
    }

    private fun cleanFeedText(raw: String): String = cleanArticleBody(raw).take(MAX_SUMMARY_LENGTH)

    private fun cleanArticleBody(raw: String): String {
        val plainText = Html.fromHtml(raw, Html.FROM_HTML_MODE_COMPACT).toString()
        return plainText.replace(Regex("\\s+"), " ").trim().take(MAX_ARTICLE_CONTENT_LENGTH)
    }

    private fun classifyArticle(
        title: String,
        summary: String,
        knownCategories: Collection<String>,
        content: String = ""
    ): List<String> = NewsClassifier.classifyArticle(title, summary, knownCategories, content)

    private fun categoryColor(category: String): Int = when (category) {
        "政治" -> Color.rgb(40, 91, 160)
        "军事与安全" -> Color.rgb(184, 75, 55)
        "司法" -> Color.rgb(117, 82, 155)
        "国际关系" -> Color.rgb(0, 126, 137)
        "经济与金融" -> Color.rgb(31, 132, 91)
        "科技与产业" -> Color.rgb(30, 125, 170)
        "社会与民生" -> Color.rgb(190, 116, 35)
        "历史" -> Color.rgb(135, 101, 62)
        "历史争议事件" -> Color.rgb(153, 66, 83)
        "环境与气候" -> Color.rgb(74, 133, 72)
        "健康与医学" -> Color.rgb(0, 133, 125)
        "教育、文化与体育" -> Color.rgb(112, 94, 170)
        else -> {
            val hue = Math.floorMod(category.hashCode(), 360).toFloat()
            Color.HSVToColor(floatArrayOf(hue, 0.48f, 0.68f))
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(autoRefreshRunnable)
        refreshCoordinator.shutdownNow()
        feedExecutor.shutdownNow()
        linkValidationExecutor.shutdownNow()
        articleProcessingExecutor.shutdownNow()
        reclassificationExecutor.shutdownNow()
        executor.shutdownNow()
        super.onDestroy()
    }

    private data class NewsFeedArticle(
        val title: String,
        val link: String,
        val publishedAt: String,
        val summary: String = "",
        val categories: List<String> = emptyList(),
        val content: String = "",
        val publisher: String = ""
    )

    companion object {
                private const val MAX_PARALLEL_FEEDS = 12
        private const val MAX_PARALLEL_LINK_CHECKS = 8
        private const val LINK_CHECK_CACHE_MS = 24 * 60 * 60 * 1000L
        private const val CATEGORY_PAGE_SIZE = 50
        private const val RULE_CLASSIFICATION_VERSION = 11
        private const val CATEGORY_CACHE_PREFS = "atlas_startup_cache"
        private const val CATEGORY_CACHE_KEY = "category_counts_v1"
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_ARTICLE_CONTENT_LENGTH = 100_000
    }
}
