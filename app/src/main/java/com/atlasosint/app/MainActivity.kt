package com.atlasosint.app

import android.app.Activity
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
    private lateinit var qwenModelManager: QwenModelManager
    private lateinit var qwenNewsRater: QwenNewsRater
    private lateinit var modelActionView: TextView
    private var modelDownloadTask: QwenModelManager.DownloadTask? = null
    private val qwenRatingQueue = java.util.ArrayDeque<ArchivedArticle>()
    private val qwenRatingViews = java.util.concurrent.ConcurrentHashMap<String, TextView>()
    private var qwenRatingActive = false
    private var activeQwenRatingLink: String? = null
    // Keep a per-session attempt set so a failed item cannot trap the queue in a retry loop.
    private val qwenRatingAttemptedLinks = mutableSetOf<String>()
    private var qwenRatingRequestId = 0L
    @Volatile private var appIsForeground = false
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
                if (appIsForeground && !isFinishing && !isDestroyed) {
                    mainHandler.postDelayed(this, AUTO_REFRESH_INTERVAL_MS)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        archiveDb = NewsArchiveDbHelper(this)
        qwenModelManager = QwenModelManager(this)
        qwenNewsRater = QwenNewsRater(qwenModelManager)
        NewsRefreshScheduler.schedule(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 24, 20, 16)
        }

        // Keep only concise technical guidance above the category list.
        root.addView(TextView(this).apply {
            text = "分类说明：每篇报道可匹配一个或多个类别；每个类别都必须有标题内容依据。\n更新机制：前台定时检查，后台联网自动刷新；报道保存在本机。"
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

        modelActionView = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(30, 112, 170))
            setPadding(0, 4, 0, 12)
            isClickable = true
            setOnClickListener { handleModelAction() }
        }
        root.addView(modelActionView)
        refreshModelAction()

        contentContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scrollView = ScrollView(this).apply { addView(contentContainer) }
        root.addView(scrollView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
        // If the model was installed previously, initialize its native engine
        // in the background before the user opens a category for the first time.
        if (qwenModelManager.hasModelFile()) {
            statusView.text = "本地模型已安装；正在后台预加载 AI 引擎…"
            qwenNewsRater.prepare { ready ->
                mainHandler.post {
                    if (!isDestroyed && appIsForeground) {
                        statusView.text = if (ready) {
                            "本地 AI 引擎已就绪；新闻评级可直接开始。"
                        } else {
                            "本地模型已安装；AI 引擎初始化失败，评级时将重试。"
                        }
                    }
                }
            }
        }
        // Render cached categories on the first frame; keep database and network work off the UI thread.
        categoryCounts = readCachedCategoryCounts()
        renderCurrentScreen()
    }

    override fun onStart() {
        super.onStart()
        appIsForeground = true

        // Load the existing local category index first. Network refresh and
        // archive reclassification must never gate the first category render.
        executor.execute {
            val counts = archiveDb.getCategoryCounts()
            cacheCategoryCounts(counts)
            val pendingRatings = if (qwenModelManager.hasModelFile()) {
                archiveDb.markRecentFallbackRatingsPending(12)
                prepareUnratedArticlesForAi(8)
            } else emptyList()
            mainHandler.post {
                pendingRatings.forEach(::enqueueQwenRating)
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
        mainHandler.postDelayed(autoRefreshRunnable, AUTO_REFRESH_INTERVAL_MS)
    }

    override fun onStop() {
        appIsForeground = false
        mainHandler.removeCallbacks(autoRefreshRunnable)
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
            try {
                var received = 0
                fetchAllNewsArticles { batch, completed, sourceTotal, failed ->
                    if (!appIsForeground) return@fetchAllNewsArticles
                    received += batch.size
                    mainHandler.post {
                        if (isFinishing || isDestroyed || !appIsForeground) return@post
                        statusView.text = "后台实时更新：已完成 $completed/$sourceTotal 个新闻源，获取 $received 条报道，失败 $failed 个；新报道正在陆续入库…"
                    }
                    if (batch.isNotEmpty()) {
                        articleProcessingExecutor.execute { processFetchedArticles(batch, finishRefresh = false) }
                    }
                }
                articleProcessingExecutor.execute {
                    if (appIsForeground) {
                        mainHandler.post {
                            if (isFinishing || isDestroyed || !appIsForeground) return@post
                            val now = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                            statusView.text = "本轮更新完成：共获取 $received 条报道（$now）。"
                        }
                    }
                    refreshInProgress.set(false)
                }
            } catch (error: Exception) {
                refreshInProgress.set(false)
                showRefreshFailure(error)
            }
        }
    }

    private fun processFetchedArticles(articles: List<NewsFeedArticle>, finishRefresh: Boolean = true) {
        try {
            if (!appIsForeground) return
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
            if (!appIsForeground) return
            archiveDb.saveArticles(classifiedArticles.map { article ->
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
            val modelAvailable = qwenModelManager.hasModelFile()
            classifiedArticles.forEach { article ->
                archiveDb.saveRating(
                    article.link,
                    QwenNewsRater.Result(
                        level = 0,
                        label = "AI 待评级",
                        summary = "",
                        rationale = "等待 Qwen 模型完成事件影响评估。",
                        facts = "",
                        inferences = "",
                        uncertainties = "",
                        confidence = 0.0,
                        usedFallback = false
                    ),
                    aiPending = true
                )
            }
            val newRatingTasks = if (modelAvailable) classifiedArticles.sortedByDescending { it.publishedAt }.map { article ->
                ArchivedArticle(
                    title = article.title,
                    link = article.link,
                    publishedAt = article.publishedAt,
                    summary = article.summary,
                    categories = article.categories,
                    content = article.content,
                    publisher = article.publisher
                )
            } else emptyList()
            if (newRatingTasks.isNotEmpty()) {
                mainHandler.post { newRatingTasks.forEach(::enqueueQwenRating) }
            }
            val counts = archiveDb.getCategoryCounts()
            val totalArchived = archiveDb.getTotalArticleCount()
            cacheCategoryCounts(counts)
            mainHandler.post {
                if (isFinishing || isDestroyed || !appIsForeground) return@post
                val updatedAt = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
                categoryCounts = counts
                statusView.text =
                    "已入库 ${newArticles.size} 条新报道；本机累计保存 ${totalArchived} 条（${updatedAt}），其余新闻源继续加载…"
                renderCurrentScreen()
            }

        } catch (error: Exception) {
            showRefreshFailure(error)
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
        qwenRatingViews.clear()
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
            val matches = archiveDb.getArticlesByCategory(category, CATEGORY_PAGE_SIZE, offset)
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
                    val ratingView = TextView(this).apply {
                        textSize = 12f
                        setPadding(9, 5, 9, 5)
                    }
                    qwenRatingViews[article.link] = ratingView
                    val displayRating = article.rating ?: QwenNewsRater.Result(
                        level = 0,
                        label = "AI 待评级",
                        summary = "",
                        rationale = "等待 Qwen 模型完成事件影响评估。",
                        facts = "",
                        inferences = "",
                        uncertainties = "",
                        confidence = 0.0,
                        usedFallback = false
                    )
                    showQwenRating(ratingView, displayRating)
                    if (displayRating.label == "AI 待评级" || displayRating.label == "AI 评级中") {
                        enqueueQwenRating(article)
                    }
                    titleLine.addView(ratingView)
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

    private fun refreshModelAction() {
        modelActionView.text = if (qwenModelManager.hasModelFile()) {
            "本地 Qwen 模型已安装：新闻评级将使用本机 AI（点击重新检查）"
        } else {
            "启用 AI 新闻评级：下载约 329 MiB 的 Qwen 本地模型（仅下载一次）"
        }
    }

    private fun handleModelAction() {
        if (modelDownloadTask != null) {
            modelDownloadTask?.cancel()
            modelActionView.isEnabled = false
            modelActionView.text = "正在取消模型下载…"
            return
        }
        if (qwenModelManager.hasModelFile()) {
            refreshModelAction()
            Toast.makeText(this, "本地模型已就绪；新报道将在入库后后台评级。", Toast.LENGTH_LONG).show()
            return
        }

        modelActionView.isEnabled = false
        modelActionView.text = "正在准备下载 Qwen 模型…"
        modelDownloadTask = qwenModelManager.download(object : QwenModelManager.Callback {
            private var lastReportedPercent = -1

            override fun onProgress(downloadedBytes: Long, totalBytes: Long) {
                val percent = if (totalBytes > 0) (downloadedBytes * 100 / totalBytes).toInt() else 0
                if (percent == lastReportedPercent) return
                lastReportedPercent = percent
                mainHandler.post {
                    if (isDestroyed) return@post
                    modelActionView.text = "正在下载本地 AI 模型：$percent%（点击可取消）"
                    modelActionView.isEnabled = true
                }
            }

            override fun onComplete(modelFile: java.io.File) {
                mainHandler.post {
                    if (isDestroyed) return@post
                    modelDownloadTask = null
                    modelActionView.isEnabled = true
                    refreshModelAction()
                    statusView.text = "Qwen 模型下载完成；正在后台初始化 AI 引擎…"
                    qwenNewsRater.prepare { ready ->
                        articleProcessingExecutor.execute {
                            archiveDb.markRecentFallbackRatingsPending(12)
                            val pending = prepareUnratedArticlesForAi(12)
                            mainHandler.post {
                                if (isDestroyed) return@post
                                statusView.text = if (ready) {
                                    "Qwen 模型已就绪；新报道将在入库后后台评级。"
                                } else {
                                    "模型已下载；引擎初始化失败，评级任务会在后台重试。"
                                }
                                pending.forEach(::enqueueQwenRating)
                            }
                        }
                    }
                    if (selectedCategory != null) renderCurrentScreen()
                }
            }

            override fun onCancelled() {
                mainHandler.post {
                    if (isDestroyed) return@post
                    modelDownloadTask = null
                    modelActionView.isEnabled = true
                    refreshModelAction()
                    statusView.text = "模型下载已取消；现有新闻和本地归档不受影响。"
                }
            }

            override fun onError(error: Exception) {
                mainHandler.post {
                    if (isDestroyed) return@post
                    modelDownloadTask = null
                    modelActionView.isEnabled = true
                    refreshModelAction()
                    statusView.text = "模型下载失败：${error.message ?: "未知错误"}。AI 评级暂不可用。"
                }
            }
        })
        modelActionView.text = "正在下载本地 AI 模型…"
    }

    private fun prepareUnratedArticlesForAi(limit: Int): List<ArchivedArticle> {
        archiveDb.getArticlesWithoutRating(limit).forEach { article ->
            archiveDb.saveRating(
                article.link,
                QwenNewsRater.Result(
                    level = 0,
                    label = "AI 待评级",
                    summary = "",
                    rationale = "等待 Qwen 模型完成事件影响评估。",
                    facts = "",
                    inferences = "",
                    uncertainties = "",
                    confidence = 0.0,
                    usedFallback = false
                ),
                aiPending = true
            )
        }
        return archiveDb.getPendingQwenRatings(limit)
    }

    private fun enqueueQwenRating(article: ArchivedArticle) {
        if (!qwenModelManager.hasModelFile() || isDestroyed) return
        if (article.link in qwenRatingAttemptedLinks ||
            activeQwenRatingLink == article.link ||
            qwenRatingQueue.any { it.link == article.link }
        ) return
        // A visible article should jump ahead of background backlog.
        if (qwenRatingViews.containsKey(article.link)) {
            qwenRatingQueue.addFirst(article)
        } else {
            qwenRatingQueue.addLast(article)
        }
        processNextQwenRating()
    }

    private fun processNextQwenRating() {
        if (qwenRatingActive || isDestroyed) return
        if (qwenRatingQueue.isEmpty()) {
            // Recover pending work in bounded batches after interrupted sessions.
            try {
                articleProcessingExecutor.execute {
                    val pending = runCatching { archiveDb.getPendingQwenRatings(32) }
                        .getOrDefault(emptyList())
                    if (pending.isNotEmpty()) {
                        mainHandler.post {
                            pending.filterNot { it.link in qwenRatingAttemptedLinks }
                                .forEach(::enqueueQwenRating)
                        }
                    }
                }
            } catch (_: Exception) {
                // Activity teardown must not leave a phantom active rating.
            }
            return
        }

        val article = qwenRatingQueue.removeFirst()
        if (!qwenRatingAttemptedLinks.add(article.link)) {
            processNextQwenRating()
            return
        }

        qwenRatingActive = true
        activeQwenRatingLink = article.link
        val requestId = ++qwenRatingRequestId
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        val timeoutResult = QwenNewsRater.Result(
            level = 0,
            label = "AI 评级失败",
            summary = article.title,
            rationale = "本条 AI 推理等待超时；已跳过此条并继续处理后续报道。",
            facts = "",
            inferences = "",
            uncertainties = "未获得有效的模型输出；本条没有正式评级。",
            confidence = 0.0,
            usedFallback = false
        )
        lateinit var watchdog: Runnable
        watchdog = Runnable {
            completeQwenRating(article, requestId, timeoutResult, completed, watchdog)
        }
        mainHandler.postDelayed(watchdog, QWEN_RATING_WATCHDOG_MS)

        try {
            qwenNewsRater.rate(
                article.title,
                article.summary,
                article.content,
                object : QwenNewsRater.Callback {
                    override fun onProgress(level: Int) {
                        mainHandler.post {
                            if (isDestroyed || requestId != qwenRatingRequestId) return@post
                            qwenRatingViews[article.link]?.let {
                                showQwenProvisionalRating(it, level)
                            }
                        }
                    }

                    override fun onResult(result: QwenNewsRater.Result) {
                        completeQwenRating(article, requestId, result, completed, watchdog)
                    }
                }
            )
        } catch (_: Exception) {
            completeQwenRating(article, requestId, timeoutResult, completed, watchdog)
        }
    }

    private fun completeQwenRating(
        article: ArchivedArticle,
        requestId: Long,
        result: QwenNewsRater.Result,
        completed: java.util.concurrent.atomic.AtomicBoolean,
        watchdog: Runnable
    ) {
        if (!completed.compareAndSet(false, true)) return
        mainHandler.removeCallbacks(watchdog)

        // Persistence errors are isolated from queue control: one bad database write
        // must never prevent the next article from starting.
        try {
            articleProcessingExecutor.execute {
                val saved = runCatching {
                    archiveDb.saveRating(article.link, result, aiPending = result.level !in 1..5)
                }.isSuccess
                mainHandler.post {
                    if (isDestroyed) return@post
                    if (saved) {
                        qwenRatingViews[article.link]?.let { showQwenRating(it, result) }
                    } else {
                        qwenRatingViews[article.link]?.let(::showQwenSaveFailure)
                        statusView.text = "一条 AI 结果未能写入本地数据库；评级队列已继续。"
                    }
                }
            }
        } catch (_: Exception) {
            mainHandler.post {
                if (isDestroyed) return@post
                qwenRatingViews[article.link]?.let(::showQwenSaveFailure)
                statusView.text = "一条 AI 结果未能写入本地数据库；评级队列已继续。"
            }
        }

        // Release the active slot independently of the database write. The next
        // inference can begin as soon as this article's model callback completes.
        mainHandler.post {
            if (isDestroyed || requestId != qwenRatingRequestId) return@post
            qwenRatingActive = false
            activeQwenRatingLink = null
            processNextQwenRating()
        }
    }

    private fun showQwenProvisionalRating(view: TextView, level: Int) {
        val label = when (level) {
            5 -> "极高"
            4 -> "高"
            3 -> "中等"
            2 -> "低"
            else -> "极低"
        }
        view.text = "AI 初判：$label"
        view.setTextColor(when (level) {
            5 -> Color.rgb(180, 35, 24)
            4 -> Color.rgb(194, 65, 12)
            3 -> Color.rgb(29, 78, 216)
            else -> Color.rgb(102, 112, 133)
        })
        view.setBackgroundColor(when (level) {
            5 -> Color.rgb(254, 226, 226)
            4 -> Color.rgb(255, 237, 213)
            3 -> Color.rgb(219, 234, 254)
            else -> Color.rgb(242, 244, 247)
        })
        view.contentDescription = "Qwen 模型已输出初步等级，正在完成评级依据和不确定性分析。"
    }

    private fun showQwenSaveFailure(view: TextView) {
        view.text = "AI 结果未保存"
        view.setTextColor(Color.rgb(102, 112, 133))
        view.setBackgroundColor(Color.rgb(242, 244, 247))
        view.contentDescription = "模型已返回结果，但本地数据库写入失败；下次启动后可重新评级。"
    }

    private fun showQwenRating(view: TextView, result: QwenNewsRater.Result) {
        view.text = when {
            result.level in 1..5 -> "AI：${result.label}"
            result.label == "AI 评级中" -> "AI 评级中"
            result.label == "AI 待评级" -> "AI 待评级"
            else -> "AI 评级失败"
        }
        view.setTextColor(when (result.level) {
            5 -> Color.rgb(180, 35, 24)
            4 -> Color.rgb(194, 65, 12)
            3 -> Color.rgb(29, 78, 216)
            else -> Color.rgb(102, 112, 133)
        })
        view.setBackgroundColor(when (result.level) {
            5 -> Color.rgb(254, 226, 226)
            4 -> Color.rgb(255, 237, 213)
            3 -> Color.rgb(219, 234, 254)
            else -> Color.rgb(242, 244, 247)
        })
        view.contentDescription = result.rationale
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
        if (received == 0) {
            throw IOException("所有新闻来源均未获取到有效报道（失败 " + failed + "/" + fetchTasks.size + " 个）")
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
        modelDownloadTask?.cancel()
        qwenRatingQueue.clear()
        qwenRatingViews.clear()
        qwenNewsRater.close()
        qwenModelManager.close()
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
        private const val AUTO_REFRESH_INTERVAL_MS = 15 * 60 * 1000L
        private const val MAX_PARALLEL_FEEDS = 12
        private const val MAX_PARALLEL_LINK_CHECKS = 8
        private const val LINK_CHECK_CACHE_MS = 24 * 60 * 60 * 1000L
        private const val CATEGORY_PAGE_SIZE = 50
        private const val RULE_CLASSIFICATION_VERSION = 11
        private const val QWEN_RATING_WATCHDOG_MS = 105_000L
        private const val CATEGORY_CACHE_PREFS = "atlas_startup_cache"
        private const val CATEGORY_CACHE_KEY = "category_counts_v1"
        private const val MAX_SUMMARY_LENGTH = 400
        private const val MAX_ARTICLE_CONTENT_LENGTH = 100_000
    }
}
