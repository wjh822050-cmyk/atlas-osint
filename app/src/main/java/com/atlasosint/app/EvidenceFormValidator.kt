package com.atlasosint.app

/** Validation shared by the evidence form and its unit tests. */
object EvidenceFormValidator {
    fun validate(title: String, url: String): String? {
        val normalizedTitle = title.trim()
        val normalizedUrl = url.trim()
        return when {
            normalizedTitle.isEmpty() -> "请填写资料标题"
            normalizedTitle.length > 500 -> "资料标题不能超过 500 个字符"
            normalizedUrl.isEmpty() -> "请填写公开来源 URL"
            normalizedUrl.length > LocalEvidenceStore.MAX_URL_LENGTH -> "来源 URL 不能超过 ${LocalEvidenceStore.MAX_URL_LENGTH} 个字符"
            !EvidenceUrlValidator.isValidHttpUrl(normalizedUrl) -> "请输入有效的 http/https 来源链接"
            else -> null
        }
    }
}
