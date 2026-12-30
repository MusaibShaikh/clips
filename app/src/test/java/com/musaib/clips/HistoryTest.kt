package com.musaib.clips

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTest {
    private fun of(vararg texts: String) = texts.fold(emptyList<Clip>()) { clips, t -> History.add(clips, t) }

    private fun List<Clip>.texts() = map { it.text }

    @Test
    fun newestComesFirstAndRepeatsMoveToTop() {
        assertEquals(listOf("a", "b"), of("a", "b", "a").texts())
    }

    @Test
    fun blankAndOversizedTextIsIgnored() {
        assertTrue(of("   ", "x".repeat(History.MAX_CHARS + 1)).isEmpty())
    }

    @Test
    fun oldUnpinnedItemsAreDroppedButPinnedOnesStay() {
        var clips = of("keep")
        clips = History.togglePin(clips, clips.single().id)
        repeat(History.MAX_UNPINNED + 5) { clips = History.add(clips, "item $it") }

        assertEquals(History.MAX_UNPINNED + 1, clips.size)
        assertEquals("keep", clips.last().text)
    }

    @Test
    fun copyingAPinnedItemAgainKeepsItPinned() {
        var clips = of("a", "b")
        clips = History.togglePin(clips, clips.last().id)

        assertTrue(History.add(clips, "a").first().pinned)
    }

    @Test
    fun imagesAreDeduplicatedByNameAndKeptApartFromText() {
        var clips = of("a")
        clips = History.addImage(clips, "one.png")
        clips = History.addImage(clips, "two.png")
        clips = History.addImage(clips, "one.png")

        assertEquals(listOf("one.png", "two.png", null), clips.map { it.image })
        assertEquals(3, clips.map { it.id }.distinct().size)
    }

    @Test
    fun searchIgnoresCaseAndSkipsPictures() {
        val clips = History.addImage(of("Hello World", "other"), "one.png")

        assertEquals(listOf("Hello World"), History.search(clips, " world ").texts())
        assertEquals(clips, History.search(clips, "  "))
    }

    @Test
    fun undoBringsBackDeletedItemsAndKeepsNewerCopies() {
        val before = of("a", "b")
        val now = History.add(History.clear(before), "c")

        val restored = History.restore(before, now)

        assertEquals(listOf("c", "b", "a"), restored.texts())
        assertEquals(3, restored.map { it.id }.distinct().size)
    }

    @Test
    fun clearKeepsPinnedAndDeleteRemovesOne() {
        var clips = of("a", "b")
        clips = History.togglePin(clips, clips.first().id)

        assertEquals(listOf("b"), History.clear(clips).texts())
        assertEquals(listOf("a"), History.delete(clips, clips.first().id).texts())
    }

    @Test
    fun pinnedItemsAreShownFirst() {
        val clips = listOf(Clip(3, "new"), Clip(2, "kept", pinned = true), Clip(1, "old"))
        assertEquals(listOf(2L, 3L, 1L), History.search(clips, "").map { it.id })
    }
}
