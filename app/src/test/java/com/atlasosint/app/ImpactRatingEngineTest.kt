package com.atlasosint.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactRatingEngineTest {
    private val datasetText = File("src/main/assets/impact-reference-dataset-v1.json").readText()
    private val references = ImpactRatingEngine.loadReferences(datasetText)

    @Test
    fun loadsExactlyTwentyFiveApprovedSamplesWithFiveAtEachLevel() {
        assertEquals(25, references.size)
        (1..5).forEach { level ->
            assertEquals(5, references.count { it.level == level })
        }
        assertEquals(25, references.map { it.id }.distinct().size)
    }

    @Test
    fun exactReferenceArticlesAlwaysKeepTheirHumanApprovedGrade() {
        references.forEach { reference ->
            val result = ImpactRatingEngine.rate(reference.title, references = references)
            assertEquals("reference id=${reference.id}", reference.level, result.level)
            assertTrue(result.isExactMatch)
            assertEquals(1.0, result.confidence, 0.0)
        }
    }

    @Test
    fun usesSummaryAndFullBodyAsAdditionalArticleEvidence() {
        val result = ImpactRatingEngine.rate(
            title = "英国地区公共服务受到影响",
            summary = "主供水管爆裂，约2.2万人短暂失去供水，学校停课。",
            body = "当地设置临时供水点，维修期间多个社区的正常供水受到影响。",
            references = references
        )
        assertTrue(result.level in 1..5)
        assertNotNull(result.reference)
    }

    @Test
    fun unrelatedHeadlinesUseNeutralProvisionalGradeInsteadOfInventingSimilarity() {
        val result = ImpactRatingEngine.rate(
            "一种全新天文观测方法获得实验室验证",
            references = references
        )
        assertEquals(3, result.level)
        assertEquals(null, result.reference)
        assertTrue(result.confidence >= 0.0)
    }

    @Test
    fun bundledAssetMatchesTheCanonicalDocumentationDataset() {
        val canonical = File("../docs/impact-rating/reference-dataset-v1.json").readText()
        assertEquals(canonical, datasetText)
    }
}
