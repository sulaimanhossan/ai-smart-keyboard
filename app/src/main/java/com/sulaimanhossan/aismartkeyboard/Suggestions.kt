package com.sulaimanhossan.aismartkeyboard

/**
 * On-device next-word suggestions from a small built-in frequency list.
 * No network, no learning — just common words and common follow-ups.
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

    /** Up to 4 suggestions for the context; [lastWord] empty -> defaults. */
    fun forContext(bengali: Boolean, lastWord: String): List<String> {
        val next = if (bengali) bnNext[lastWord] else enNext[lastWord]
        if (!next.isNullOrEmpty()) return next.take(4)
        return (if (bengali) bnDefaults else enDefaults).take(4)
    }
}
