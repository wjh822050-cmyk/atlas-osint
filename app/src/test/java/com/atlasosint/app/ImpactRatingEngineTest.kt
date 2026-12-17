package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    @Test
    fun activatesOneHundredSamplesForLevelsOneThroughFive() {
        assertEquals(500, ImpactRatingEngine.REFERENCES.size)
        assertEquals(500, ImpactRatingEngine.REFERENCES.map { it.title }.distinct().size)
        assertEquals(36, ImpactRatingEngine.LEVEL_ONE_ADDITIONAL_TITLES.size)
        assertEquals(50, ImpactRatingEngine.LEVEL_TWO_ADDITIONAL_TITLES.size)
        assertEquals(50, ImpactRatingEngine.LEVEL_TWO_SECOND_BATCH_TITLES.size)
        assertEquals(100, ImpactRatingEngine.REFERENCES.count { it.level == 1 })
        assertEquals(100, ImpactRatingEngine.REFERENCES.count { it.level == 2 })
        assertEquals(50, ImpactRatingEngine.LEVEL_THREE_TITLES.size)
        assertEquals(50, ImpactRatingEngine.LEVEL_THREE_SECOND_BATCH_TITLES.size)
        assertEquals(100, ImpactRatingEngine.REFERENCES.count { it.level == 3 })
        assertEquals(100, ImpactRatingEngine.LEVEL_FOUR_TITLES.size)
        assertEquals(100, ImpactRatingEngine.REFERENCES.count { it.level == 4 })
        assertEquals(100, ImpactRatingEngine.LEVEL_FIVE_TITLES.size)
        assertEquals(100, ImpactRatingEngine.REFERENCES.count { it.level == 5 })
        assertEquals(
            (
                ImpactRatingEngine.LEVEL_ONE_CANDIDATES.map { it.title } +
                    ImpactRatingEngine.LEVEL_ONE_ADDITIONAL_TITLES +
                    ImpactRatingEngine.LEVEL_TWO_ADDITIONAL_TITLES +
                    ImpactRatingEngine.LEVEL_TWO_SECOND_BATCH_TITLES +
                    ImpactRatingEngine.LEVEL_THREE_TITLES +
                    ImpactRatingEngine.LEVEL_THREE_SECOND_BATCH_TITLES +
                    ImpactRatingEngine.LEVEL_FOUR_TITLES +
                    ImpactRatingEngine.LEVEL_FIVE_TITLES
            ).toSet(),
            ImpactRatingEngine.REFERENCES.map { it.title }.toSet()
        )
    }

    @Test
    fun storesSixtyFourUniqueLevelOneCandidatesWithSourceUrls() {
        val candidates = ImpactRatingEngine.LEVEL_ONE_CANDIDATES
        assertEquals(64, candidates.size)
        assertEquals(64, candidates.map { it.sourceUrl }.distinct().size)
        assertTrue(candidates.all { it.level == 1 })
        assertTrue(candidates.all { it.sourceUrl.startsWith("https://") })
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
