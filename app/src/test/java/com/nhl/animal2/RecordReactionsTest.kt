package com.nhl.animal2

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordReactionsTest {
    @Test
    fun reactionCanBeAddedChangedAndRemovedPerMember() {
        val first = RecordReactions.toggle(emptyMap(), "member-1", "❤️")
        val changed = RecordReactions.toggle(first, "member-1", "👍")
        val removed = RecordReactions.toggle(changed, "member-1", "👍")

        assertEquals(mapOf("member-1" to "❤️"), first)
        assertEquals(mapOf("member-1" to "👍"), changed)
        assertEquals(emptyMap<String, String>(), removed)
    }

    @Test
    fun summaryCountsEachMembersReaction() {
        val summary = RecordReactions.summarize(
            mapOf("member-1" to "❤️", "member-2" to "❤️", "member-3" to "🐾")
        )

        assertEquals("❤️ 2  🐾 1", summary)
    }
}
