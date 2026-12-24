package com.wallstreet.domain.usecase.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FeedbackValidationTest {

    @Test
    fun `blank message is rejected`() {
        assertNotNull(FeedbackValidation.validate(""))
        assertNotNull(FeedbackValidation.validate("   "))
    }

    @Test
    fun `message under ten characters is rejected`() {
        assertNotNull(FeedbackValidation.validate("too short"))
    }

    @Test
    fun `a message of ten characters or more is accepted`() {
        assertNull(FeedbackValidation.validate("This button crashes the app every time"))
    }

    @Test
    fun `leading and trailing whitespace does not count toward the length`() {
        assertEquals(
            "same result trimmed or not",
            FeedbackValidation.validate("short") != null,
            FeedbackValidation.validate("   short   ") != null
        )
    }
}
