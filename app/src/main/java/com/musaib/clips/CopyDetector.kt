package com.musaib.clips

/**
 * Guesses from on-screen labels whether something was just copied, because Android does not tell
 * background apps. Kept free of Android types so it can be unit tested.
 */
object CopyDetector {
    private const val MAX_BUTTON_LABEL = 40
    private const val MAX_MESSAGE = 80

    /** A tapped button or menu item. [copy] and [cut] are the system labels in the phone's language. */
    fun isCopyClick(labels: List<String>, copy: String, cut: String) = labels.any {
        it.equals(copy, ignoreCase = true) ||
            it.equals(cut, ignoreCase = true) ||
            (it.length <= MAX_BUTTON_LABEL && it.startsWith("copy", ignoreCase = true))
    }

    /** A short toast or announcement such as "Link copied". */
    fun isCopiedMessage(labels: List<String>) =
        labels.any { it.length <= MAX_MESSAGE && it.contains("copied", ignoreCase = true) }
}
