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

    /** What to show: pinned first, narrowed to text containing [query] (pictures have nothing to match). */
    fun search(clips: List<Clip>, query: String): List<Clip> {
        val wanted = query.trim()
        val matches = if (wanted.isEmpty()) clips else clips.filter { it.image == null && it.text.contains(wanted, ignoreCase = true) }
        return matches.sortedByDescending { it.pinned }
    }

    /** Undoes a delete or clear: [before] comes back, keeping anything copied since. */
    fun restore(before: List<Clip>, now: List<Clip>): List<Clip> {
        val last = before.maxOfOrNull { it.id } ?: 0
        val added = now.filter { new -> before.none { it.text == new.text && it.image == new.image } }
        return trim(added.mapIndexed { index, clip -> clip.copy(id = last + index + 1) } + before)
    }

    private fun trim(clips: List<Clip>): List<Clip> {
        var unpinned = 0
        return clips.filter { it.pinned || ++unpinned <= MAX_UNPINNED }
    }
}
