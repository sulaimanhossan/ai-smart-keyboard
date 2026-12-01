package com.sulaimanhossan.aismartkeyboard

/**
 * On-device word learning and clipboard history — pure Kotlin, no Android
 * dependencies, so the ranking/history logic is JVM-unit-testable.
 *
 * Learning: every word the user commits is counted in a frequency map
 * (capped at [MAX_WORDS] entries). Nothing ever leaves the device.
 */
object WordLearner {

    const val MAX_WORDS = 300
    const val MIN_WORD_LENGTH = 2

    /** True if [word] contains at least one Bengali-script character. */
    fun isBengali(word: String): Boolean = word.any { it in '\u0980'..'\u09FF' }

    /**
     * A word is learnable when it has at least [MIN_WORD_LENGTH] characters,
     * contains a letter, is not pure digits, and has no whitespace.
     */
    fun isLearnable(word: String): Boolean {
        if (word.length < MIN_WORD_LENGTH) return false
        if (word.any { it.isWhitespace() }) return false
        if (!word.any { it.isLetter() }) return false
        if (word.all { it.isDigit() }) return false
        return true
    }

    /**
     * Returns a new frequency map with [word] counted once more. Unlearnable
     * words return the map unchanged. When a brand-new word would exceed
     * [MAX_WORDS], the least frequent word(s) are evicted first.
     */
    fun record(counts: Map<String, Int>, word: String): Map<String, Int> {
        val w = word.trim()
        if (!isLearnable(w)) return counts
        val out = LinkedHashMap(counts)
        val existing = out[w]
        if (existing != null) {
            out[w] = existing + 1
            return out
        }
        while (out.size >= MAX_WORDS) {
            val victim = out.entries.minByOrNull { it.value }?.key ?: break
            out.remove(victim)
        }
        out[w] = 1
        return out
    }

    /** Most frequent learned words for the given script, most frequent first. */
    fun frequent(
        counts: Map<String, Int>,
        bengali: Boolean,
        limit: Int,
        exclude: Set<String> = emptySet()
    ): List<String> =
        counts.entries
            .filter { isBengali(it.key) == bengali && it.key !in exclude }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }

    /** Learned words that start with [prefix] (and differ from it), most frequent first. */
    fun completions(
        counts: Map<String, Int>,
        prefix: String,
        bengali: Boolean,
        limit: Int
    ): List<String> {
        if (prefix.isEmpty()) return emptyList()
        return counts.entries
            .filter {
                it.key != prefix && it.key.startsWith(prefix) &&
                    isBengali(it.key) == bengali
            }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }
}

/** Clipboard history list logic: newest first, de-duplicated, capped. */
object ClipHistory {

    const val MAX_ITEMS = 10

    /**
     * Pushes [text] to the front of [items]. Blank text is ignored; an
     * already-present copy is moved to the front instead of duplicated.
     */
    fun push(items: List<String>, text: String, cap: Int = MAX_ITEMS): List<String> {
        if (text.isBlank()) return items
        val out = ArrayList<String>(items.size + 1)
        out.add(text)
        for (item in items) if (item != text) out.add(item)
        return out.take(cap)
    }
}
