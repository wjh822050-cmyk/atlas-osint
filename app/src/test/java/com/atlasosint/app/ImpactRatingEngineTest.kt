package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    @Test
    fun preservesAllTwentyOneReviewedReferenceLevels() {
        assertEquals(46, ImpactRatingEngine.REFERENCES.size)
        val reviewed = ImpactRatingEngine.REFERENCES.filter { it.reviewed }
        assertEquals(21, reviewed.size)
        assertEquals(25, ImpactRatingEngine.REFERENCES.count { !it.reviewed })
        reviewed.forEach { reference ->
            assertEquals(
                "Reference level must remain unchanged for: ${reference.title}",
                reference.level,
                ImpactRatingEngine.rate(reference.title)
            )
        }
    }

    @Test
    fun everyArticleReceivesAnIndependentOneToFiveLevel() {
        val first = ImpactRatingEngine.rate(
            "某国央行宣布调整基准利率",
            "央行表示此举将影响金融市场和居民借贷成本。",
            "完整报道介绍政策背景、实施范围及市场反应。"
        )
        val second = ImpactRatingEngine.rate(
            "一场地区性文化活动在当地举行",
            "活动吸引当地居民参与。",
            "报道介绍活动安排和参与者情况。"
        )

        assertTrue(first in 1..5)
        assertTrue(second in 1..5)
    }

    @Test
    fun bodyAndSummaryAreAcceptedAsArticleSpecificEvidence() {
        val withoutContext = ImpactRatingEngine.rate("政府公布新措施")
        val withContext = ImpactRatingEngine.rate(
            "政府公布新措施",
            "该措施涉及跨国制裁和地区安全合作。",
            "报道详细介绍多国政府协调行动及其影响。"
        )

        assertTrue(withoutContext in 1..5)
        assertTrue(withContext in 1..5)
    }
}
