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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

class MainActivity : Activity() {
    private val executor = Executors.newSingleThreadExecutor()
    private val articleProcessingExecutor = Executors.newSingleThreadExecutor()
    private val articlePageFetchExecutor = Executors.newFixedThreadPool(3)
    private val reclassificationExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var statusView: TextView
    private lateinit var contentContainer: LinearLayout
    private lateinit var newsScrollView: ScrollView
    private lateinit var archiveDb: NewsArchiveDbHelper
    @Volatile private var appIsForeground = false
    @Volatile private var refreshGateToken: Long? = null
    @Volatile private var stoppedAfterNewArticles = false
    @Volatile private var scheduleBackgroundAfterStop = false
    private val failureRetryRunnable = Runnable {
        if (appIsForeground && !isFinishing && !isDestroyed && !stoppedAfterNewArticles) loadNewsFeeds()
    }
    private val refreshCoordinator = Executors.newSingleThreadExecutor()
    private val feedExecutor = Executors.newFixedThreadPool(MAX_PARALLEL_FEEDS)
    private val activeFeedConnections =
        java.util.concurrent.ConcurrentHashMap.newKeySet<HttpsURLConnection>()
    private val activeFeedTaskRegistry = ActiveRefreshTaskRegistry()
    @Volatile private var refreshInProgress = false
    private var pendingScrollRestore: ReaderScrollPosition? = null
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        archiveDb = NewsArchiveDbHelper.getInstance(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }

        // Keep only concise technical guidance above the category list.
        root.addView(TextView(this).apply {
            text = "分类说明：每篇报道可匹配一个或多个类别；每个类别都必须有标题内容依据。\n更新机制：发现新报道后停止自动刷新；确认没有新报道才立即继续检查。"
            textSize = 13f
            setTextColor(Color.rgb(85, 98, 115))
            setPadding(0, 0, 0, 8)
        })

        statusView = TextView(this).apply {
            text = "正在准备本地规则分类…"
            textSize = 14f
            setTextColor(Color.rgb(0, 121, 107))
            setPadding(0, 0, 0, 10)
        }
        root.addView(statusView)

        contentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        newsScrollView = ScrollView(this).apply { addView(contentContainer) }
        root.addView(newsScrollView, LinearLayout.LayoutParams(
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
        activeFeedTaskRegistry.startSession()

        // Load the existing local category index first. Network refresh and
        // archive reclassification must never gate the first category render.
        executor.execute {
            val counts = archiveDb.getCategoryCounts()
            cacheCategoryCounts(counts)
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                categoryCounts = counts
                updateStatusWhenIdle(
                    if (counts.isEmpty()) {
                        "本机暂无已分类报道；正在启动新闻源采集。"
                    } else {
                        "本机类别已加载；正在检查新闻源更新。"
                    }
                )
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
                // Classification is background maintenance; it must not replace
                // the status of an active network refresh.
            }
        }

        // Each app opening starts one immediate check. The next check is
        // determined only by the result of the current complete source round.
        stoppedAfterNewArticles = false
        scheduleBackgroundAfterStop = false
        mainHandler.removeCallbacks(failureRetryRunnable)
        loadNewsFeeds()
    }

    override fun onStop() {
        appIsForeground = false
        scheduleBackgroundAfterStop = true
        mainHandler.removeCallbacks(failureRetryRunnable)
        NewsRefreshGate.cancelPending(pendingRefreshCallback)
        activeFeedTaskRegistry.stopAndCancel()
        activeFeedConnections.forEach { connection -> connection.disconnect() }
        // Do not start the background worker while this Activity still owns
        // the refresh lease. The worker is scheduled as soon as that lease exits.
        if (!refreshInProgress) scheduleBackgroundIfNeeded()
        super.onStop()
    }

    private val pendingRefreshCallback: (Boolean) -> Unit = { shouldRefresh ->
        // A failed or cancelled background round must hand the pending foreground
        // request back to the Activity. A successful round already owns continuation.
        mainHandler.post {
            if (appIsForeground && !isFinishing && !isDestroyed) {
                if (shouldRefresh) loadNewsFeeds() else refreshCategoryCountsFromArchive()
            }
        }
    }

    private fun loadNewsFeeds() {
        if (!appIsForeground || isFinishing || isDestroyed || stoppedAfterNewArticles) return
        val gateToken = NewsRefreshGate.tryAcquire(pendingRefreshCallback) ?: return
        refreshGateToken = gateToken
        refreshInProgress = true
        statusView.text = "正在逐个检查新闻源；新报道会即时显示…"
        try {
            refreshCoordinator.execute {
                var roundCompleted = false
                var repeatImmediately = false
                var retryAfterFailure = false
                try {
                    // Counts persisted by an interrupted earlier round are carried forward.
                    var savedCount = archiveDb.getPendingNewArticleCount()
                    var completedSourceCount = 0
                    val totalSourceCount = NewsSourceCatalog.all.size
                    val round = fetchAllNewsArticles { sourceArticles ->
                        if (!appIsForeground) throw InterruptedException("应用已离开前台，停止处理新闻")
                        savedCount += processFetchedArticles(sourceArticles)
                        completedSourceCount++
                        mainHandler.post {
                            if (isFinishing || isDestroyed || !appIsForeground) return@post
                            statusView.text =
                                "已成功读取 $completedSourceCount/$totalSourceCount 个来源；新增 $savedCount 条报道。"
                        }
                    }
                    if (!appIsForeground) return@execute
                    // Read the durable total: a previous foreground round may have
                    // inserted articles before onStop cancelled the remaining feeds.
                    savedCount = archiveDb.getPendingNewArticleCount()
                    val decision = NewsRefreshDecision.decide(
                        savedCount, round.succeededSources, round.failedSources, round.totalSources
                    )
                    roundCompleted = appIsForeground &&
                        (decision != NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE)
                    when (decision) {
                        NewsRefreshDecision.STOP_AFTER_NEW_ARTICLES -> {
                            stoppedAfterNewArticles = true
                            mainHandler.removeCallbacks(failureRetryRunnable)
                            NewsRefreshScheduler.stopBackgroundRefresh(applicationContext)
                            archiveDb.clearPendingNewArticleCount()
                            mainHandler.post {
                                if (appIsForeground) {
                                    statusView.text = "发现并保存 $savedCount 条新报道；自动刷新已停止。"
                                }
                            }
                            articleProcessingExecutor.execute {
                                runCatching { enrichPendingArticleBodies() }
                                if (appIsForeground) reclassificationExecutor.execute { reclassifyArchive() }
                            }
                        }
                        NewsRefreshDecision.RETRY_AFTER_SOURCE_FAILURE -> {
                            retryAfterFailure = true
                            mainHandler.post {
                                if (appIsForeground) {
                                    statusView.text = "本轮有来源失败；不能判定为没有新报道，稍后重试。"
                                }
                            }
                        }
                        NewsRefreshDecision.CONTINUE_IMMEDIATELY -> {
                            archiveDb.clearPendingNewArticleCount()
                            repeatImmediately = true
                            mainHandler.post {
                                if (appIsForeground) {
                                    statusView.text = "全部 ${round.totalSources} 个来源均成功，没有新报道；立即继续检查。"
                                }
                            }
                        }
                    }
                } catch (error: Exception) {
                    retryAfterFailure = true
                    if (appIsForeground) showRefreshFailure(error)
                } finally {
                    releaseRefreshGate(gateToken, resumePending = !roundCompleted)
                    scheduleBackgroundIfNeeded()
                }

                if (appIsForeground && !isFinishing && !isDestroyed && repeatImmediately) {
                    mainHandler.post { loadNewsFeeds() }
                } else if (appIsForeground && !isFinishing && !isDestroyed && retryAfterFailure) {
                    mainHandler.removeCallbacks(failureRetryRunnable)
                    mainHandler.postDelayed(failureRetryRunnable, REFRESH_FAILURE_BACKOFF_MS)
                }
            }
        } catch (error: Exception) {
            releaseRefreshGate(gateToken, resumePending = false)
            scheduleBackgroundIfNeeded()
            showRefreshFailure(error)
            mainHandler.removeCallbacks(failureRetryRunnable)
            mainHandler.postDelayed(failureRetryRunnable, REFRESH_FAILURE_BACKOFF_MS)
        }
    }

    private fun scheduleBackgroundIfNeeded() {
        if (!appIsForeground && scheduleBackgroundAfterStop && !stoppedAfterNewArticles) {
            scheduleBackgroundAfterStop = false
            runCatching { NewsRefreshScheduler.schedule(applicationContext) }
                .onFailure { android.util.Log.e("MainActivity", "Could not schedule background refresh", it) }
        }
    }

    private fun releaseRefreshGate(token: Long, resumePending: Boolean = true) {
        if (refreshGateToken == token) {
            refreshGateToken = null
            refreshInProgress = false
        }
        NewsRefreshGate.release(token, resumePending = resumePending)
    }

    /** Called only from the main thread by non-refresh background work. */
    private fun updateStatusWhenIdle(message: String) {
        if (!refreshInProgress && appIsForeground && !isFinishing && !isDestroyed) {
            statusView.text = message
        }
    }

    private fun refreshCategoryCountsFromArchive() {
        executor.execute {
            val counts = archiveDb.getCategoryCounts()
            cacheCategoryCounts(counts)
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                categoryCounts = counts
                updateStatusWhenIdle("后台新闻检查已完成；本机归档已同步。")
                renderCurrentScreen()
            }
        }
    }

    private fun processFetchedArticles(articles: List<NewsFeedArticle>): Int {
        val savedCount = NewsRefreshPipeline.saveNewArticles(archiveDb, articles) { appIsForeground }
        if (savedCount > 0) {
            // The insert count is the stop/continue decision; UI refresh failures must not undo it.
            runCatching {
                val counts = archiveDb.getCategoryCounts()
                val totalArchived = archiveDb.getTotalArticleCount()
                cacheCategoryCounts(counts)
                mainHandler.post {
                    if (isFinishing || isDestroyed || !appIsForeground) return@post
                    categoryCounts = counts
                    statusView.text = "已入库 $savedCount 条新报道；本机累计保存 $totalArchived 条。"
                    pendingScrollRestore = captureReaderScrollPosition()
                    renderCurrentScreen()
                    if (selectedCategory == null) newsScrollView.post { restorePendingScrollPosition() }
                }
            }
        }
        return savedCount
    }

    private fun showRefreshFailure(error: Exception) {
        if (!appIsForeground) return
        mainHandler.post {
            if (isFinishing || isDestroyed || !appIsForeground) return@post
            statusView.text = "本次更新失败：${error.message ?: "未知错误"}。本机历史报道仍保留；稍后重试。"
        }
    }
    private fun reclassifyArchive() {
        NewsRefreshPipeline.reclassifyArchive(archiveDb) { appIsForeground }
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
    private data class ReaderScrollPosition(
        val articleLink: String?,
        val offsetFromViewportTop: Int,
        val fallbackScrollY: Int
    )

    private fun captureReaderScrollPosition(): ReaderScrollPosition {
        val currentScrollY = newsScrollView.scrollY
        for (index in 0 until contentContainer.childCount) {
            val child = contentContainer.getChildAt(index)
            val link = child.tag as? String
            if (link != null && child.bottom > currentScrollY) {
                return ReaderScrollPosition(link, child.top - currentScrollY, currentScrollY)
            }
        }
        return ReaderScrollPosition(null, 0, currentScrollY)
    }

    private fun restorePendingScrollPosition() {
        val position = pendingScrollRestore ?: return
        val anchorIndex = position.articleLink?.let { link ->
            (0 until contentContainer.childCount).firstOrNull {
                contentContainer.getChildAt(it).tag == link
            }
        }
        if (anchorIndex != null) {
            val anchor = contentContainer.getChildAt(anchorIndex)
            newsScrollView.scrollTo(0, (anchor.top - position.offsetFromViewportTop).coerceAtLeast(0))
        } else {
            newsScrollView.scrollTo(0, position.fallbackScrollY)
        }
        pendingScrollRestore = null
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
                setOnClickListener { pendingScrollRestore = null; selectedCategory = category; renderCurrentScreen() }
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
            setOnClickListener { pendingScrollRestore = null; selectedCategory = null; renderCurrentScreen() }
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
            val matches = archiveDb.getArticlesByCategory(category, CATEGORY_PAGE_SIZE, offset)
            // Rate locally on the background executor using the full archived body when available.
            val ratedMatches = matches.map { article ->
                article to ImpactRatingEngine.rate(
                    ImpactArticle(
                        title = article.title,
                        summary = article.summary,
                        content = article.content
                    )
                )
            }
            mainHandler.post {
                categoryLoading = false
                if (isFinishing || isDestroyed || !appIsForeground || selectedCategory != category) return@post
                loadingView?.let { contentContainer.removeView(it) }
                loadMoreView?.let { contentContainer.removeView(it) }
                loadMoreView = null

                if (ratedMatches.isEmpty()) {
                    contentContainer.addView(TextView(this).apply {
                        text = if (offset == 0) "目前没有归入此类别的报道。" else "没有更多报道。"
                        textSize = 15f
                        setPadding(0, 18, 0, 18)
                    })
                    restorePendingScrollPosition()
                    return@post
                }

                ratedMatches.forEachIndexed { index, ratedArticle ->
                    val article = ratedArticle.first
                    val rating = ratedArticle.second
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, 14, 0, 14)
                        isClickable = true
                        setOnClickListener { openArticleInBrowser(article.link) }
                        tag = article.link
                    }
                    val titleRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                    }
                    titleRow.addView(TextView(this).apply {
                        text = "${offset + index + 1}. ${article.title}"
                        textSize = 17f
                        setTextColor(Color.rgb(35, 91, 145))
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    titleRow.addView(TextView(this).apply {
                        text = rating.label
                        textSize = 12f
                        setTextColor(Color.rgb(110, 82, 35))
                        setPadding(8, 4, 0, 4)
                        isClickable = true
                        setOnClickListener { showImpactRatingDetails(rating, article.contentCoverage) }
                    })
                    row.addView(titleRow)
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
                restorePendingScrollPosition()
            }

        }
    }

    private fun showImpactRatingDetails(
        rating: ImpactRating,
        contentCoverage: ArticleContentCoverage
    ) {
        val coverageNote = when (contentCoverage) {
            ArticleContentCoverage.WEBPAGE_FULL_TEXT ->
                "已从登记来源的原文网页提取正文并通过质量检查；仍不保证页面中的全部信息均已覆盖。"
            ArticleContentCoverage.RSS_SYNDICATED ->
                "RSS 订阅源提供了内容片段，但未核实是否为完整网页正文。"
            ArticleContentCoverage.SUMMARY_ONLY ->
                "当前只有 RSS 摘要，没有取得完整新闻正文；评级可能受材料不足影响。"
            ArticleContentCoverage.UNKNOWN ->
                "正文覆盖情况未知，不能确认当前材料是否完整。"
        }
        val details = buildString {
            append("判定：").append(rating.label)
            append("\n材料覆盖：").append(coverageNote)
            append("\n影响范围：").append(rating.scope)
            append("\n事件状态：").append(rating.eventStatus)
            append("\n\n判断依据：").append(rating.reason)
            if (rating.evidence.isNotBlank()) {
                append("\n\n事实片段：").append(rating.evidence)
            }
            append("\n\n不确定性：").append(rating.uncertainty)
        }
        AlertDialog.Builder(this)
            .setTitle("报道影响评级详情")
            .setMessage(details)
            .setPositiveButton("关闭", null)
            .show()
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

    private fun enrichPendingArticleBodies() {
        val taskSession = activeFeedTaskRegistry.currentSession() ?: return
        NewsRefreshPipeline.enrichPendingArticleBodies(
            db = archiveDb,
            executor = articlePageFetchExecutor,
            shouldContinue = { appIsForeground },
            onTasksSubmitted = { tasks ->
                if (!activeFeedTaskRegistry.register(taskSession, tasks)) {
                    throw InterruptedException("应用已离开前台，取消正文补全")
                }
            },
            onTasksFinished = { tasks -> activeFeedTaskRegistry.remove(tasks) }
        )
    }

    private fun fetchAllNewsArticles(
        onSourceCompleted: (List<NewsFeedArticle>) -> Unit
    ): NewsFeedRound {
        if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
        val taskSession = activeFeedTaskRegistry.currentSession()
            ?: throw InterruptedException("应用已离开前台，取消本轮新闻更新")
        return NewsRefreshPipeline.collectFeeds(
            executor = feedExecutor,
            ensureActive = {
                if (!appIsForeground) throw InterruptedException("应用已离开前台，停止新闻更新")
            },
            onConnectionsOpened = { activeFeedConnections.add(it) },
            onConnectionsClosed = { activeFeedConnections.remove(it) },
            onTasksSubmitted = { tasks ->
                if (!activeFeedTaskRegistry.register(taskSession, tasks)) {
                    throw InterruptedException("应用已离开前台，取消本轮新闻更新")
                }
            },
            onTasksFinished = { tasks -> activeFeedTaskRegistry.remove(tasks) },
            onSourceCompleted = onSourceCompleted
        )
    }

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
        // Keep the shared lease until the cancelled collection exits its finally block.
        appIsForeground = false
        mainHandler.removeCallbacks(failureRetryRunnable)
        NewsRefreshGate.cancelPending(pendingRefreshCallback)
        activeFeedTaskRegistry.stopAndCancel()
        activeFeedConnections.forEach { connection -> connection.disconnect() }
        // Let a queued coordinator task start, observe the stopped foreground state, and release its lease.
        refreshCoordinator.shutdown()
        feedExecutor.shutdownNow()
        articleProcessingExecutor.shutdownNow()
        articlePageFetchExecutor.shutdownNow()
        reclassificationExecutor.shutdownNow()
        executor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val MAX_PARALLEL_FEEDS = 8
        private const val REFRESH_FAILURE_BACKOFF_MS = 30_000L
        private const val MAX_ARTICLE_PAGE_FETCHES_PER_REFRESH = 3
        private const val CONTENT_FETCH_RETRY_INTERVAL_MS = 24 * 60 * 60 * 1000L
        private const val LINK_RECHECK_INTERVAL_MS = 7 * 24 * 60 * 60 * 1000L
        private const val CATEGORY_PAGE_SIZE = 50
        private const val CATEGORY_CACHE_PREFS = "atlas_startup_cache"
        private const val CATEGORY_CACHE_KEY = "category_counts_v1"
    }
}
