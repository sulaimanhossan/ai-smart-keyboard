package com.sulaimanhossan.aismartkeyboard

/**
 * Avro-style, rule-based Bengali phonetic transliteration. Fully on-device,
 * no network, no Android dependencies (so it can be unit-tested on the JVM).
 *
 * How it works: the Latin composing buffer is tokenised with longest-match
 * first (digraphs like "kh", "ou", "ri" before single letters). A vowel uses
 * its INDEPENDENT form at the start of the buffer or right after another
 * vowel sound, and its KAR (sign) form after a consonant. Two consonants
 * with no vowel between them join automatically with hasant (্), which is
 * what makes conjuncts like ক্ট in "ektu" → এক্টু work.
 */
object PhoneticEngine {

    private sealed class Token {
        data class Cons(val base: String) : Token()
        data class Vowel(val independent: String, val kar: String, val isO: Boolean = false) : Token()
        object Anusvara : Token()   // ং, from "ng" before a consonant / at word end
        object Ya : Token()         // y → য at start, য় otherwise
        object Wa : Token()         // w → ও, or ্ব after a consonant
        data class Raw(val ch: Char) : Token()
    }

    private val digraphCons = mapOf(
        "kh" to "খ", "gh" to "ঘ", "Ng" to "ঙ", "ch" to "ছ", "jh" to "ঝ",
        "NG" to "ঞ", "Th" to "ঠ", "Dh" to "ঢ", "th" to "থ", "dh" to "ধ",
        "ph" to "ফ", "bh" to "ভ", "sh" to "শ", "Sh" to "ষ", "Rh" to "ঢ়"
    )

    private val singleCons: Map<Char, String> = mapOf(
        'k' to "ক", 'g' to "গ", 'c' to "চ", 'j' to "জ", 'T' to "ট", 'D' to "ড",
        'N' to "ণ", 't' to "ত", 'd' to "দ", 'n' to "ন", 'p' to "প", 'f' to "ফ",
        'b' to "ব", 'v' to "ভ", 'm' to "ম", 'z' to "য", 'r' to "র", 'l' to "ল",
        's' to "স", 'h' to "হ", 'R' to "ড়"
    )

    // Digraph vowel -> (independent form, kar form)
    private val digraphVowels = mapOf(
        "oi" to ("ঐ" to "ৈ"),
        "ou" to ("ঔ" to "ৌ"),
        "ri" to ("ঋ" to "ৃ")
    )

    // Single vowel -> (independent form, kar form)
    private val singleVowels: Map<Char, Pair<String, String>> = mapOf(
        'a' to ("আ" to "া"), 'A' to ("আ" to "া"),
        'i' to ("ই" to "ি"), 'I' to ("ঈ" to "ী"),
        'u' to ("উ" to "ু"), 'U' to ("ঊ" to "ূ"),
        'e' to ("এ" to "ে"),
        'o' to ("ও" to "ো"), 'O' to ("ও" to "ো")
    )

    fun transliterate(input: String): String {
        if (input.isEmpty()) return ""
        val tokens = tokenize(input)
        val out = StringBuilder()
        var lastCons = false
        var lastConsBase = ""
        for ((idx, tok) in tokens.withIndex()) {
            when (tok) {
                is Token.Cons -> {
                    if (lastCons) out.append('্')
                    out.append(tok.base)
                    lastCons = true
                    lastConsBase = tok.base
                }
                is Token.Vowel -> {
                    if (lastCons) {
                        // A vowel sound (even a silent/inherent one) breaks a conjunct.
                        if (!(tok.isO && oIsInherent(tokens, idx, lastConsBase))) {
                            out.append(tok.kar)
                        }
                    } else {
                        out.append(tok.independent)
                    }
                    lastCons = false
                    lastConsBase = ""
                }
                Token.Anusvara -> {
                    out.append('ং')
                    lastCons = false
                    lastConsBase = ""
                }
                Token.Ya -> {
                    if (out.isEmpty()) {
                        out.append('য')
                        lastConsBase = "য"
                    } else {
                        out.append("য়")
                        lastConsBase = "য়"
                    }
                    lastCons = true
                }
                Token.Wa -> {
                    if (lastCons) {
                        out.append("্ব")
                        lastConsBase = "ব"
                    } else {
                        out.append('ও')
                        lastCons = false
                        lastConsBase = ""
                    }
                }
                is Token.Raw -> {
                    out.append(tok.ch)
                    lastCons = false
                    lastConsBase = ""
                }
            }
        }
        return out.toString()
    }

    /**
     * Avro's common 'o' behaviour: after a consonant, 'o' is the inherent
     * vowel (no ো sign) when the next sound is a consonant that ends the
     * word or is itself followed by another consonant — kemon → কেমন,
     * sundor → সুন্দর, mon → মন — and word-finally after ড়/ঢ় (boR → বড়).
     * Otherwise after a consonant it is ো (valo → ভালো, moTa → মোটা,
     * kono → কোনো). This is the common-case rule; full Avro carries a
     * longer exception table.
     */
    private fun oIsInherent(tokens: List<Token>, idx: Int, lastConsBase: String): Boolean {
        val next = tokens.getOrNull(idx + 1) ?: return lastConsBase == "ড়" || lastConsBase == "ঢ়"
        if (!isConsonantLike(next)) return false
        if (idx + 1 == tokens.size - 1) return true
        return isConsonantLike(tokens[idx + 2])
    }

    private fun isConsonantLike(t: Token): Boolean =
        t is Token.Cons || t is Token.Anusvara || t is Token.Ya || t is Token.Wa

    private fun tokenize(s: String): List<Token> {
        val out = ArrayList<Token>()
        var i = 0
        while (i < s.length) {
            val two = if (i + 1 < s.length) s.substring(i, i + 2) else ""
            when {
                digraphCons.containsKey(two) -> {
                    out.add(Token.Cons(digraphCons.getValue(two)))
                    i += 2
                }
                digraphVowels.containsKey(two) -> {
                    val (ind, kar) = digraphVowels.getValue(two)
                    out.add(Token.Vowel(ind, kar))
                    i += 2
                }
                two == "ng" -> {
                    // ঙ before a vowel (it can take the vowel's kar), ং otherwise.
                    if (i + 2 < s.length && isVowelStart(s, i + 2)) {
                        out.add(Token.Cons("ঙ"))
                    } else {
                        out.add(Token.Anusvara)
                    }
                    i += 2
                }
                else -> {
                    val c = s[i]
                    when {
                        singleCons.containsKey(c) -> out.add(Token.Cons(singleCons.getValue(c)))
                        singleVowels.containsKey(c) -> {
                            val (ind, kar) = singleVowels.getValue(c)
                            out.add(Token.Vowel(ind, kar, isO = (c == 'o' || c == 'O')))
                        }
                        c == 'y' -> out.add(Token.Ya)
                        c == 'w' -> out.add(Token.Wa)
                        c == 'x' -> out.add(Token.Cons("ক্স"))
                        else -> out.add(Token.Raw(c))
                    }
                    i += 1
                }
            }
        }
        return out
    }

    private fun isVowelStart(s: String, pos: Int): Boolean {
        if (pos >= s.length) return false
        val two = if (pos + 1 < s.length) s.substring(pos, pos + 2) else ""
        if (digraphVowels.containsKey(two)) return true
        return singleVowels.containsKey(s[pos])
    }
}
