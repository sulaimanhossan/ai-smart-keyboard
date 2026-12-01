package com.sulaimanhossan.aismartkeyboard

/**
 * On-device next-word suggestions. Ranking:
 *   1. words the user has learned (see [WordLearner]) that match the current
 *      prefix, or that fit the context, most frequent first;
 *   2. the built-in context follow-ups and defaults.
 * No network; the learned map never leaves the device.
 */
object Suggestions {

    private val bnDefaults = listOf("আমি", "তুমি", "ভালো", "কি", "না")
    private val enDefaults = listOf("I", "You", "Hello", "Please", "Thanks")

    private val bnNext = mapOf(
        "আমি" to listOf("ভালো", "বাংলা", "একজন", "এখন"),
        "তুমি" to listOf("কেমন", "ভালো", "কোথায়", "আসবে"),
        "ভালো" to listOf("আছি", "লাগছে", "থাকো", "করে"),
        "কেমন" to listOf("আছো", "আছেন", "চলছে"),
        "আসসালামু" to listOf("আলাইকুম"),
        "ধন্যবাদ" to listOf("তোমাকে", "আপনাকে"),
        "আল্লাহ" to listOf("হাফেজ", "আকবার", "ভরসা")
    )

    private val enNext = mapOf(
        "I" to listOf("am", "will", "love", "want"),
        "You" to listOf("are", "can", "will"),
        "Thank" to listOf("you"),
        "Thanks" to listOf("a lot", "for everything"),
        "Good" to listOf("morning", "night", "luck"),
        "Hello" to listOf("everyone", "there")
    )

    private fun defaults(bengali: Boolean) = if (bengali) bnDefaults else enDefaults

    private fun nextFor(bengali: Boolean, lastWord: String): List<String> =
        (if (bengali) bnNext[lastWord] else enNext[lastWord]) ?: emptyList()

    /** Every built-in word, for prefix completion. */
    private fun builtinPool(bengali: Boolean): List<String> {
        val pool = ArrayList<String>()
        pool.addAll(defaults(bengali))
        pool.addAll((if (bengali) bnNext else enNext).values.flatten())
        return pool.distinct()
    }

    /**
     * Up to 4 suggestions.
     *
     * With a non-empty [prefix] (word being typed): learned completions by
     * frequency, then built-in completions. Without a prefix: learned words
     * that are also built-in follow-ups of [lastWord] first (by frequency),
     * then other frequent learned words, then the built-in follow-ups in
     * their original order, then the defaults. With an empty [learned] map
     * this reduces to the original built-in behaviour.
     */
    fun forContext(
        bengali: Boolean,
        lastWord: String,
        prefix: String = "",
        learned: Map<String, Int> = emptyMap()
    ): List<String> {
        if (prefix.isNotEmpty()) {
            val out = ArrayList<String>()
            out.addAll(WordLearner.completions(learned, prefix, bengali, 4))
            for (word in builtinPool(bengali)) {
                if (!word.equals(prefix, ignoreCase = true) &&
                    word.startsWith(prefix, ignoreCase = true) && word !in out
                ) out.add(word)
            }
            return out.take(4)
        }
        val out = ArrayList<String>()
        val next = nextFor(bengali, lastWord)
        // Learned words that fit this context, most frequent first.
        out.addAll(
            next.filter { (learned[it] ?: 0) > 0 }
                .sortedByDescending { learned[it] ?: 0 }
        )
        // Other words the user actually types a lot.
        out.addAll(WordLearner.frequent(learned, bengali, 4, out.toSet()))
        // Built-in follow-ups in their original order, then the defaults.
        out.addAll(next)
        out.addAll(defaults(bengali))
        return out.distinct().take(4)
    }
}
