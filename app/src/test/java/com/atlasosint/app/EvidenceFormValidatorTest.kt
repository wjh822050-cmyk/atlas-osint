package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EvidenceFormValidatorTest {
    @Test
    fun acceptsTrimmedTitleAndValidHttpUrl() {
        assertNull(EvidenceFormValidator.validate("  Report  ", " https://example.com/source "))
    }

    @Test
    fun rejectsBlankTitleAndUrl() {
        assertEquals("请填写资料标题", EvidenceFormValidator.validate("   ", "https://example.com"))
        assertEquals("请填写公开来源 URL", EvidenceFormValidator.validate("Report", "  "))
    }

    @Test
    fun rejectsOversizedTitleAndUrl() {
        assertEquals("资料标题不能超过 500 个字符", EvidenceFormValidator.validate("x".repeat(501), "https://example.com"))
        assertEquals("来源 URL 不能超过 ${LocalEvidenceStore.MAX_URL_LENGTH} 个字符", EvidenceFormValidator.validate("Report", "https://example.com/" + "x".repeat(LocalEvidenceStore.MAX_URL_LENGTH)))
    }

    @Test
    fun rejectsNonHttpAndMalformedUrls() {
        assertEquals("请输入有效的 http/https 来源链接", EvidenceFormValidator.validate("Report", "javascript:alert(1)"))
        assertEquals("请输入有效的 http/https 来源链接", EvidenceFormValidator.validate("Report", "https://"))
    }
}
