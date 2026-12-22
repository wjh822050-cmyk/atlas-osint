package com.atlasosint.app.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchTaskValidatorTest {
    @Test
    fun rejectsBlankObjectives() {
        assertFalse(ResearchTaskValidator.isValid(""))
        assertFalse(ResearchTaskValidator.isValid("   \n\t"))
    }

    @Test
    fun acceptsNonBlankObjectivesWithoutChangingTheirContent() {
        assertTrue(ResearchTaskValidator.isValid("调查某项政策的实施情况"))
    }
}
