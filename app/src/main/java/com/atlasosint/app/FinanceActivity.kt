package com.atlasosint.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Target-driven financial/company lookup using the SEC's free public EDGAR APIs.
 * The contact email is user-supplied because SEC requests must identify the caller.
 */
class FinanceActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var queryInput: EditText
    private lateinit var emailInput: EditText
    private lateinit var status: TextView
    private lateinit var output: TextView
    private lateinit var searchButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "金融与企业数据"
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(0xFFF5F7FA.toInt())
        }
        root.addView(TextView(this).apply {
            text = "金融与企业数据 · SEC EDGAR"
            textSize = 19f
            setTextColor(0xFF172333.toInt())
        })
        root.addView(TextView(this).apply {
            text = "按公司名称、股票代码或 10 位 CIK 查询上市公司申报文件与 XBRL 财务事实。"
            textSize = 13f
            setTextColor(0xFF536477.toInt())
            setPadding(0, dp(6), 0, dp(10))
        })
        queryInput = EditText(this).apply {
            hint = "公司名称 / 股票代码 / CIK，例如 AAPL"
            singleLine = true
        }
        root.addView(queryInput)
        emailInput = EditText(this).apply {
            hint = "联系邮箱（SEC 请求标识必填）"
            singleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setText(getSharedPreferences("sec_settings", MODE_PRIVATE).getString("contact_email", ""))
        }
        root.addView(emailInput)
        searchButton = Button(this).apply {
            text = "查询企业"
            isAllCaps = false
            setOnClickListener { searchCompany() }
        }
        root.addView(searchButton)
        status = TextView(this).apply {
            text = "数据来自美国证券交易委员会 SEC 官方公开接口。"
            textSize = 12f
            setTextColor(0xFF738195.toInt())
            setPadding(0, dp(8), 0, dp(8))
        }
        root.addView(status)
        val scroll = ScrollView(this)
        output = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF26384A.toInt())
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(0xFFFFFFFF.toInt())
        }
        scroll.addView(output)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun searchCompany() {
        val query = queryInput.text.toString().trim()
        val email = emailInput.text.toString().trim()
        if (query.isBlank()) {
            status.text = "请输入公司名称、股票代码或 CIK。"
            return
        }
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            status.text = "请填写有效联系邮箱，用于满足 SEC 请求标识要求。"
            return
        }
        getSharedPreferences("sec_settings", MODE_PRIVATE).edit().putString("contact_email", email).apply()
        searchButton.isEnabled = false
        status.text = "正在查询 SEC 企业登记、申报记录和财务数据…"
        output.text = ""
        worker.execute {
            try {
                val result = loadCompany(query, email)
                runOnUiThread {
                    output.text = result
                    status.text = "查询完成 · SEC EDGAR 官方数据"
                    searchButton.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "查询失败：${e.message ?: e.javaClass.simpleName}"
                    searchButton.isEnabled = true
                }
            }
        }
    }

    private fun loadCompany(query: String, email: String): String {
        val company = if (query.matches(Regex("\\d{1,10}"))) {
            JSONObject().put("cik_str", query.toLong()).put("title", "CIK ${query}").put("ticker", "")
        } else {
            findCompany(query, email)
        }
        val cik = company.optLong("cik_str")
        if (cik <= 0L) throw IllegalStateException("未找到对应企业，请尝试股票代码或 CIK。")
        val cik10 = String.format(Locale.US, "%010d", cik)
        val name = company.optString("title", "未知企业")
        val ticker = company.optString("ticker", "")
        val submissions = getJson("https://data.sec.gov/submissions/CIK${cik10}.json", email)
        val facts = getJson("https://data.sec.gov/api/xbrl/companyfacts/CIK${cik10}.json", email)

        val lines = StringBuilder()
        lines.append(name).append("\n")
        lines.append("CIK：").append(cik10)
        if (ticker.isNotBlank()) lines.append(" · 股票代码：").append(ticker)
        lines.append("\n数据接口：SEC EDGAR · data.sec.gov\n\n")
        lines.append("一、近期申报文件\n")
        val recent = submissions.optJSONObject("filings")?.optJSONObject("recent")
        if (recent != null) {
            val forms = recent.optJSONArray("form")
            val dates = recent.optJSONArray("filingDate")
            val reportDates = recent.optJSONArray("reportDate")
            val accessions = recent.optJSONArray("accessionNumber")
            val docs = recent.optJSONArray("primaryDocument")
            val count = minOf(forms?.length() ?: 0, 8)
            for (i in 0 until count) {
                val form = forms?.optString(i).orEmpty()
                val filed = dates?.optString(i).orEmpty()
                val period = reportDates?.optString(i).orEmpty()
                val accession = accessions?.optString(i).orEmpty().replace("-", "")
                val document = docs?.optString(i).orEmpty()
                lines.append("• ").append(filed).append(" · ").append(form)
                if (period.isNotBlank() && period != "null") lines.append(" · 报告期 ").append(period)
                lines.append("\n")
                if (accession.isNotBlank() && document.isNotBlank()) {
                    lines.append("  https://www.sec.gov/Archives/edgar/data/")
                        .append(cik).append("/").append(accession).append("/").append(document).append("\n")
                }
            }
        } else {
            lines.append("暂无申报记录。\n")
        }

        lines.append("\n二、主要财务事实（XBRL）\n")
        val gaap = facts.optJSONObject("facts")?.optJSONObject("us-gaap")
        val metrics = listOf(
            "营业收入" to listOf("RevenueFromContractWithCustomerExcludingAssessedTax", "Revenues", "SalesRevenueNet"),
            "净利润" to listOf("NetIncomeLoss", "ProfitLoss"),
            "总资产" to listOf("Assets"),
            "总负债" to listOf("Liabilities"),
            "经营活动现金流" to listOf("NetCashProvidedByUsedInOperatingActivities")
        )
        for ((label, concepts) in metrics) {
            val fact = concepts.firstNotNullOfOrNullCompat { concept -> gaap?.optJSONObject(concept) }
            if (fact == null) {
                lines.append("• ").append(label).append("：该企业 XBRL 数据中未找到对应项目\n")
                continue
            }
            val units = fact.optJSONObject("units") ?: JSONObject()
            val unitKeys = units.keys()
            if (!unitKeys.hasNext()) {
                lines.append("• ").append(label).append("：无可用单位数据\n")
                continue
            }
            val unit = unitKeys.next()
            val values = units.optJSONArray(unit) ?: continue
            val latest = mutableListOf<JSONObject>()
            val seen = HashSet<String>()
            for (i in values.length() - 1 downTo 0) {
                val item = values.optJSONObject(i) ?: continue
                val filed = item.optString("filed")
                val form = item.optString("form")
                val key = item.optString("end") + "|" + form
                if (filed.isBlank() || !seen.add(key)) continue
                if (form != "10-K" && form != "10-Q" && form != "20-F" && form != "40-F") continue
                latest.add(item)
                if (latest.size >= 3) break
            }
            lines.append("• ").append(label).append("：")
            if (latest.isEmpty()) {
                lines.append("暂无近期申报值\n")
            } else {
                lines.append("\n")
                latest.forEach { item ->
                    lines.append("  ").append(item.optString("end"))
                        .append(" · ").append(item.optString("form"))
                        .append(" · ").append(formatNumber(item.optDouble("val")))
                        .append(" ").append(unit)
                        .append("（申报 ").append(item.optString("filed")).append("）\n")
                }
            }
        }
        lines.append("\n说明：财务数值按 SEC 原始 XBRL 单位展示；不同公司会计口径可能不同，不能直接视为已统一的可比指标。")
        return lines.toString()
    }

    private fun findCompany(query: String, email: String): JSONObject {
        val root = getJson("https://www.sec.gov/files/company_tickers.json", email)
        val normalized = query.trim().uppercase(Locale.US)
        val entries = root.keys()
        var partial: JSONObject? = null
        while (entries.hasNext()) {
            val item = root.optJSONObject(entries.next()) ?: continue
            val ticker = item.optString("ticker").uppercase(Locale.US)
            val title = item.optString("title")
            if (ticker == normalized) return item
            if (partial == null && title.contains(query, ignoreCase = true)) partial = item
        }
        return partial ?: throw IllegalStateException("SEC 企业代码表中没有匹配项。")
    }

    private fun getJson(address: String, email: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 15000
            useCaches = false
            setRequestProperty("User-Agent", "ATLAS-OSINT/0.47.0 $email")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Encoding", "gzip")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("SEC HTTP $code")
            val bytes = connection.inputStream.use { input ->
                if (connection.contentEncoding.equals("gzip", true)) java.util.zip.GZIPInputStream(input).use { it.readBytes() }
                else input.readBytes()
            }
            return JSONObject(String(bytes, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }

    private inline fun <T, R : Any> Iterable<T>.firstNotNullOfOrNullCompat(transform: (T) -> R?): R? {
        for (element in this) {
            val result = transform(element)
            if (result != null) return result
        }
        return null
    }

    private fun formatNumber(value: Double): String =
        if (value.isNaN() || value.isInfinite()) "—" else String.format(Locale.US, "%,.0f", value)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
