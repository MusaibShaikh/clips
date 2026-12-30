package com.musaib.clips

/** A text item, or an image item when [image] holds the file name of the stored picture. */
data class Clip(val id: Long, val text: String, val pinned: Boolean = false, val image: String? = null)

/** List rules, newest first. Kept free of Android types so they can be unit tested. */
object History {
    const val MAX_UNPINNED = 25
    const val MAX_CHARS = 100_000

    fun add(clips: List<Clip>, text: String): List<Clip> {
        if (text.isBlank() || text.length > MAX_CHARS) return clips
        return insert(clips, Clip(0, text))
    }

    fun addImage(clips: List<Clip>, image: String) = insert(clips, Clip(0, "", image = image))

    private fun insert(clips: List<Clip>, new: Clip): List<Clip> {
        fun same(other: Clip) = other.text == new.text && other.image == new.image
        val entry = clips.find(::same) ?: new.copy(id = (clips.maxOfOrNull { it.id } ?: 0) + 1)
        return trim(listOf(entry) + clips.filterNot(::same))
    }

    fun togglePin(clips: List<Clip>, id: Long) =
        trim(clips.map { if (it.id == id) it.copy(pinned = !it.pinned) else it })

    fun delete(clips: List<Clip>, id: Long) = clips.filter { it.id != id }

    fun clear(clips: List<Clip>) = clips.filter { it.pinned }

    private fun trim(clips: List<Clip>): List<Clip> {
        var unpinned = 0
        return clips.filter { it.pinned || ++unpinned <= MAX_UNPINNED }
    }
}
