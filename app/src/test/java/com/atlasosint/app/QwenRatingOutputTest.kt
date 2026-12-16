package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class QwenRatingOutputTest {
    @Test
    fun parsesStructuredModelRating() {
        val output = QwenRatingOutput.parse(
            """{"level":4,"summary":"跨境军事行动","rationale":"已发生的跨境打击","facts":"报道确认打击发生","inferences":"可能引发地区升级","uncertainties":"后续影响未知","confidence":0.82}"""
        )
        requireNotNull(output)
        assertEquals(4, output.level)
        assertEquals("跨境军事行动", output.summary)
        assertEquals(0.82, output.confidence, 0.0001)
        assertEquals("报道确认打击发生", output.facts)
    }

    @Test
    fun parsesEscapedJsonStrings() {
        val output = QwenRatingOutput.parse(
            """{"level":2,"summary":"标题含有 \"引号\"","rationale":"第一行\n第二行","confidence":0.5}"""
        )
        requireNotNull(output)
        assertEquals("标题含有 \"引号\"", output.summary)
        assertEquals("第一行\n第二行", output.rationale)
    }

    @Test
    fun rejectsOutOfRangeLevelAndMissingRequiredFields() {
        assertNull(QwenRatingOutput.parse("""{"level":6,"summary":"x","rationale":"y","confidence":0.8}"""))
        assertNull(QwenRatingOutput.parse("""{"level":3,"summary":"x","confidence":0.8}"""))
        assertNull(QwenRatingOutput.parse("not json"))
    }

    @Test
    fun convertsParsedResultToLevelLabel() {
        val result = requireNotNull(
            QwenRatingOutput.parse("""{"level":5,"summary":"重大事件","rationale":"影响范围广","confidence":0.9}""")
        ).toResult()
        assertEquals("极高", result.label)
        assertFalse(result.usedFallback)
    }
}
