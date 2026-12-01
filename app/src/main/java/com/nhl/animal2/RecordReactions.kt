package com.nhl.animal2

object RecordReactions {
    val choices = listOf("❤️", "👍", "👏", "😊", "🐾", "🎉")

    fun toggle(reactions: Map<String, String>, uid: String, emoji: String): Map<String, String> {
        if (uid.isBlank() || emoji !in choices) return reactions
        return reactions.toMutableMap().apply {
            if (get(uid) == emoji) remove(uid) else put(uid, emoji)
        }
    }

    fun summarize(reactions: Map<String, String>): String =
        reactions.values.groupingBy { it }.eachCount()
            .toList()
            .sortedBy { choices.indexOf(it.first).let { index -> if (index < 0) Int.MAX_VALUE else index } }
            .joinToString("  ") { (emoji, count) -> "$emoji $count" }
}
