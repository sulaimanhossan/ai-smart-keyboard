import com.sulaimanhossan.aismartkeyboard.ClipHistory
import com.sulaimanhossan.aismartkeyboard.PhoneticEngine
import com.sulaimanhossan.aismartkeyboard.Suggestions
import com.sulaimanhossan.aismartkeyboard.WordLearner

/**
 * Standalone JVM test runner for the phonetic engine, the word-learning
 * ranking and the clipboard-history logic.
 * Build & run (from the project root):
 *   kotlinc app/src/main/java/com/sulaimanhossan/aismartkeyboard/PhoneticEngine.kt \
 *           app/src/main/java/com/sulaimanhossan/aismartkeyboard/WordLearner.kt \
 *           app/src/main/java/com/sulaimanhossan/aismartkeyboard/Suggestions.kt \
 *           phonetic-test/TestMain.kt -include-runtime -d phonetic-test/build/test.jar
 *   java -jar phonetic-test/build/test.jar
 */
fun main() {
    var failures = 0
    fun check(name: String, got: Any?, expected: Any?) {
        val ok = got == expected
        if (!ok) failures++
        println((if (ok) "PASS" else "FAIL") + "  " + name + " -> " + got +
            (if (ok) "" else "  (expected " + expected + ")"))
    }

    // ---------------------------------------------------------- phonetic engine (26 checks)
    val cases = listOf(
        // Required cases
        "ami" to "আমি",
        "bangla" to "বাংলা",
        "kemon" to "কেমন",
        "bhai" to "ভাই",
        "Dhaka" to "ঢাকা",
        "khub" to "খুব",
        "sundor" to "সুন্দর",
        // Extra coverage
        "amar" to "আমার",
        "tumi" to "তুমি",
        "valo" to "ভালো",
        "boR" to "বড়",
        "kono" to "কোনো",
        "moNDol" to "\u09AE\u09A3\u09CD\u09A1\u09B2",
        "mon" to "মন",
        "song" to "সং",
        "rong" to "রং",
        "ekTu" to "এক্টু",
        "khela" to "খেলা",
        "likhi" to "লিখি",
        "kriShi" to "কৃষি",
        "moTa" to "মোটা",
        "ek" to "এক",
        "a" to "আ",
        "ou" to "ঔ",
        "" to ""
    )
    var phoneticFailures = 0
    for ((input, expected) in cases) {
        val got = PhoneticEngine.transliterate(input)
        val ok = got == expected
        if (!ok) phoneticFailures++
        println((if (ok) "PASS" else "FAIL") + "  \"" + input + "\" -> \"" + got + "\"" +
            (if (ok) "" else "  (expected \"" + expected + "\")"))
    }
    // Full sentence, word by word (the service composes one word at a time)
    val sentence = "ami bangla likhi"
    val rendered = sentence.split(" ").joinToString(" ") { PhoneticEngine.transliterate(it) }
    val expectedSentence = "আমি বাংলা লিখি"
    val sOk = rendered == expectedSentence
    if (!sOk) phoneticFailures++
    println((if (sOk) "PASS" else "FAIL") + "  sentence \"" + sentence + "\" -> \"" + rendered + "\"")
    println("PHONETIC: " + (26 - phoneticFailures) + "/26 passed")
    failures += phoneticFailures

    // ---------------------------------------------------------- word learning
    check("learnable: bengali word", WordLearner.isLearnable("বাংলা"), true)
    check("learnable: english word", WordLearner.isLearnable("hello"), true)
    check("learnable: single char rejected", WordLearner.isLearnable("a"), false)
    check("learnable: pure latin digits rejected", WordLearner.isLearnable("123"), false)
    check("learnable: pure bengali digits rejected", WordLearner.isLearnable("১২৩"), false)
    check("learnable: whitespace rejected", WordLearner.isLearnable("দুই শব্দ"), false)
    check("learnable: punctuation rejected", WordLearner.isLearnable("!!"), false)

    var counts = emptyMap<String, Int>()
    counts = WordLearner.record(counts, "বাংলা")
    counts = WordLearner.record(counts, "বাংলা")
    counts = WordLearner.record(counts, "hello")
    counts = WordLearner.record(counts, "x") // too short: ignored
    check("record: counts accumulate", counts, mapOf("বাংলা" to 2, "hello" to 1))

    check(
        "frequent: script filter + frequency order",
        WordLearner.frequent(counts, bengali = true, limit = 4),
        listOf("বাংলা")
    )
    check(
        "frequent: english side",
        WordLearner.frequent(counts, bengali = false, limit = 4),
        listOf("hello")
    )

    var comp = emptyMap<String, Int>()
    comp = WordLearner.record(comp, "বাংলাদেশ")
    comp = WordLearner.record(comp, "বাংলাদেশ")
    comp = WordLearner.record(comp, "বাংলা")
    comp = WordLearner.record(comp, "ভালো")
    check(
        "completions: prefix matches by frequency",
        WordLearner.completions(comp, "বাং", bengali = true, limit = 4),
        listOf("বাংলাদেশ", "বাংলা")
    )
    check(
        "completions: exact word excluded",
        WordLearner.completions(comp, "বাংলা", bengali = true, limit = 4),
        listOf("বাংলাদেশ")
    )
    check(
        "completions: wrong script excluded",
        WordLearner.completions(comp, "বাং", bengali = false, limit = 4),
        emptyList<String>()
    )

    // Cap: recording MAX+5 distinct words keeps exactly MAX, evicting the rarest.
    var big = emptyMap<String, Int>()
    big = WordLearner.record(big, "ঘনঘন") // will be raised to a high count below
    repeat(9) { big = WordLearner.record(big, "ঘনঘন") }
    for (i in 1..(WordLearner.MAX_WORDS + 5)) {
        big = WordLearner.record(big, "শব্দ" + i.toString().map { c -> "০১২৩৪৫৬৭৮৯"[c - '0'] }.joinToString(""))
    }
    check("record: cap holds", big.size, WordLearner.MAX_WORDS)
    check("record: frequent word survives eviction", big.containsKey("ঘনঘন"), true)

    // ---------------------------------------------------------- suggestion ranking
    check(
        "suggestions: built-in fallback unchanged (context)",
        Suggestions.forContext(bengali = true, lastWord = "আমি"),
        listOf("ভালো", "বাংলা", "একজন", "এখন")
    )
    check(
        "suggestions: built-in fallback unchanged (defaults)",
        Suggestions.forContext(bengali = false, lastWord = ""),
        listOf("I", "You", "Hello", "Please")
    )
    val learned = mapOf("এখন" to 5, "নিজের" to 3, "hello" to 7)
    check(
        "suggestions: learned context word ranked first",
        Suggestions.forContext(bengali = true, lastWord = "আমি", learned = learned).first(),
        "এখন"
    )
    check(
        "suggestions: learned frequent word surfaces",
        Suggestions.forContext(bengali = true, lastWord = "", learned = learned),
        listOf("এখন", "নিজের", "আমি", "তুমি")
    )
    check(
        "suggestions: learned completions beat built-ins",
        Suggestions.forContext(bengali = false, lastWord = "", prefix = "he", learned = mapOf("hello" to 2, "hey" to 1)),
        listOf("hello", "hey", "Hello")
    )

    // ---------------------------------------------------------- clipboard history
    var hist = emptyList<String>()
    hist = ClipHistory.push(hist, "প্রথম")
    hist = ClipHistory.push(hist, "দ্বিতীয়")
    check("history: newest first", hist, listOf("দ্বিতীয়", "প্রথম"))
    hist = ClipHistory.push(hist, "প্রথম")
    check("history: duplicate moves to front", hist, listOf("প্রথম", "দ্বিতীয়"))
    check("history: blank ignored", ClipHistory.push(hist, "  "), hist)
    var full = emptyList<String>()
    for (i in 1..12) full = ClipHistory.push(full, "আইটেম$i")
    check("history: capped at 10", full.size, ClipHistory.MAX_ITEMS)
    check("history: newest kept", full.first(), "আইটেম12")

    println("----")
    println(if (failures == 0) "ALL TESTS PASSED" else "$failures TEST(S) FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
