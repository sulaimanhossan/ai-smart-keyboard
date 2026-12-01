import com.sulaimanhossan.aismartkeyboard.PhoneticEngine

/**
 * Standalone JVM test runner for the phonetic engine.
 * Build & run (from the project root):
 *   kotlinc app/src/main/java/com/sulaimanhossan/aismartkeyboard/PhoneticEngine.kt \
 *           phonetic-test/TestMain.kt -include-runtime -d phonetic-test/build/test.jar
 *   java -jar phonetic-test/build/test.jar
 */
fun main() {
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
    var failures = 0
    for ((input, expected) in cases) {
        val got = PhoneticEngine.transliterate(input)
        val ok = got == expected
        if (!ok) failures++
        println((if (ok) "PASS" else "FAIL") + "  \"" + input + "\" -> \"" + got + "\"" +
            (if (ok) "" else "  (expected \"" + expected + "\")"))
    }
    // Full sentence, word by word (the service composes one word at a time)
    val sentence = "ami bangla likhi"
    val rendered = sentence.split(" ").joinToString(" ") { PhoneticEngine.transliterate(it) }
    val expectedSentence = "আমি বাংলা লিখি"
    val sOk = rendered == expectedSentence
    if (!sOk) failures++
    println((if (sOk) "PASS" else "FAIL") + "  sentence \"" + sentence + "\" -> \"" + rendered + "\"")

    println("----")
    println(if (failures == 0) "ALL TESTS PASSED" else "$failures TEST(S) FAILED")
    if (failures > 0) kotlin.system.exitProcess(1)
}
