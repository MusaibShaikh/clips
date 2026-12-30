package com.musaib.clips

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopyDetectorTest {
    private fun click(label: String) = CopyDetector.isCopyClick(listOf(label), "Copy", "Cut")

    @Test
    fun copyAndCutButtonsAreRecognised() {
        listOf("Copy", "cut", "Copy image", "Copy link address").forEach { assertTrue(it, click(it)) }
        assertTrue(CopyDetector.isCopyClick(listOf("Kopieren"), "Kopieren", "Ausschneiden"))
    }

    @Test
    fun otherButtonsAreIgnored() {
        listOf("Paste", "Share", "Copyright and licences for this application and its parts").forEach {
            assertFalse(it, click(it))
        }
    }

    @Test
    fun onlyShortCopiedMessagesCount() {
        assertTrue(CopyDetector.isCopiedMessage(listOf("Link copied to clipboard")))
        assertFalse(CopyDetector.isCopiedMessage(listOf("He copied " + "x".repeat(100))))
    }
}
