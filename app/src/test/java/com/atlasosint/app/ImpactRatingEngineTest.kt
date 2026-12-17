package com.atlasosint.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    @Test
    fun calibrationContainsOnlyExplicitlyUserConfirmedExamples() {
        assertEquals(12, ImpactRatingEngine.REFERENCES.size)
        assertEquals(12, ImpactRatingEngine.REFERENCES.map { it.title }.distinct().size)
        assertEquals(0, ImpactRatingEngine.REFERENCES.count { it.level == 1 })
        assertEquals(0, ImpactRatingEngine.REFERENCES.count { it.level == 2 })
        assertEquals(1, ImpactRatingEngine.REFERENCES.count { it.level == 3 })
        assertEquals(9, ImpactRatingEngine.REFERENCES.count { it.level == 4 })
        assertEquals(2, ImpactRatingEngine.REFERENCES.count { it.level == 5 })
    }

    @Test
    fun everyConfirmedExampleRetainsItsUserAssignedLevel() {
        ImpactRatingEngine.REFERENCES.forEach { reference ->
            assertEquals(reference.title, reference.level, ImpactRatingEngine.rate(reference.title))
        }
    }

    @Test
    fun incomingArticlesStillReceiveAnIndependentOneToFiveLevel() {
        val examples = listOf(
            Triple("某国央行宣布调整基准利率", "央行表示此举将影响金融市场和居民借贷成本。", "报道介绍政策背景、实施范围及市场反应。"),
            Triple("一场地区性文化活动在当地举行", "活动吸引当地居民参与。", "报道介绍活动安排和参与者情况。"),
            Triple("政府公布新措施", "该措施涉及跨国制裁和地区安全合作。", "报道介绍多国政府协调行动及其影响。")
        )

        examples.forEach { (title, summary, body) ->
            assertTrue(ImpactRatingEngine.rate(title, summary, body) in 1..5)
        }
    }
}
