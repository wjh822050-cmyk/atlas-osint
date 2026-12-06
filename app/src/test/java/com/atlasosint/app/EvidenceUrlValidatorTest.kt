package com.atlasosint.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EvidenceUrlValidatorTest {
    @Test
    fun acceptsHttpAndHttpsUrlsWithHosts() {
        assertTrue(EvidenceUrlValidator.isValidHttpUrl("https://example.com/report"))
        assertTrue(EvidenceUrlValidator.isValidHttpUrl("http://example.org"))
        assertTrue(EvidenceUrlValidator.isValidHttpUrl("https://example.com:443/path"))
        assertTrue(EvidenceUrlValidator.isValidHttpUrl("  https://example.com/path  "))
    }

    @Test
    fun rejectsMissingHostUnsupportedSchemesAndMalformedUrls() {
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("https://"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("http:///path"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("ftp://example.com/file"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("javascript:alert(1)"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("not a url"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("https://example.com/["))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("https://example.com:"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl("https://example.com:99999"))
        assertFalse(EvidenceUrlValidator.isValidHttpUrl(""))
    }
}
