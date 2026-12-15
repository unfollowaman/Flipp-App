package com.example

import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.exceptions.InvalidPdfException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class UnlockPdfValidationTest {

    @Test
    fun badPasswordWithBlankInputPromptsForOpenPassword() {
        val result = classifyUnlockFailure(
            throwable = BadPasswordException("Bad user password"),
            passwordWasBlank = true
        )
        assertTrue(result.isPasswordError)
        assertTrue(result.message.contains("requires an open password", ignoreCase = true))
    }

    @Test
    fun badPasswordWithNonBlankInputReportsIncorrectPassword() {
        val result = classifyUnlockFailure(
            throwable = BadPasswordException("Bad user password"),
            passwordWasBlank = false
        )
        assertTrue(result.isPasswordError)
        assertTrue(result.message.contains("Incorrect password", ignoreCase = true))
    }

    @Test
    fun wrappedSecurityExceptionIsClassifiedAsPasswordError() {
        val wrapped = RuntimeException("Decrypt failed", SecurityException("Password required"))
        val result = classifyUnlockFailure(
            throwable = wrapped,
            passwordWasBlank = false
        )
        assertTrue(result.isPasswordError)
    }

    @Test
    fun invalidOrCorruptPdfIsNotMisclassifiedAsPasswordError() {
        val invalid = classifyUnlockFailure(
            throwable = InvalidPdfException("PDF header signature not found."),
            passwordWasBlank = false
        )
        assertFalse(invalid.isPasswordError)
        assertTrue(invalid.message.contains("valid PDF", ignoreCase = true))

        val io = classifyUnlockFailure(
            throwable = IOException("Unexpected EOF"),
            passwordWasBlank = true
        )
        assertFalse(io.isPasswordError)
    }
}
