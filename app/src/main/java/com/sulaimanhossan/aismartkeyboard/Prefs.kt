package com.sulaimanhossan.aismartkeyboard

import android.content.Context

/** SharedPreferences access shared by the keyboard service and the activities. */
object Prefs {
    private const val FILE = "ai_keyboard_prefs"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun darkTheme(ctx: Context): Boolean = prefs(ctx).getBoolean("dark_theme", true)
    fun setDarkTheme(ctx: Context, v: Boolean) =
        prefs(ctx).edit().putBoolean("dark_theme", v).apply()

    fun numberRow(ctx: Context): Boolean = prefs(ctx).getBoolean("number_row", true)
    fun setNumberRow(ctx: Context, v: Boolean) =
        prefs(ctx).edit().putBoolean("number_row", v).apply()

    /**
     * The direct-Bengali layout's own number row. OFF by default — the direct
     * layout already has 7 rows without it, and Bengali digits stay one tap
     * away in the ?123 symbols layout. The Settings toggle turns it back on.
     */
    fun numberRowDirect(ctx: Context): Boolean = prefs(ctx).getBoolean("number_row_direct", false)
    fun setNumberRowDirect(ctx: Context, v: Boolean) =
        prefs(ctx).edit().putBoolean("number_row_direct", v).apply()

    fun vibrate(ctx: Context): Boolean = prefs(ctx).getBoolean("vibrate", true)
    fun setVibrate(ctx: Context, v: Boolean) =
        prefs(ctx).edit().putBoolean("vibrate", v).apply()

    /** "phonetic" or "direct" — the Bengali mode the keyboard opens in. */
    fun defaultBnMode(ctx: Context): String = prefs(ctx).getString("bn_mode", "phonetic") ?: "phonetic"
    fun setDefaultBnMode(ctx: Context, v: String) =
        prefs(ctx).edit().putString("bn_mode", v).apply()

    // ------------------------------------------------------------ clipboard history

    // Entries are joined with a control character; each clipboard item is
    // Base64-encoded so arbitrary copied text round-trips losslessly.
    private const val SEP = "\u0001"
    private const val FIELD_SEP = "\u0002"

    /** Clipboard history, newest first (max [ClipHistory.MAX_ITEMS]). */
    fun clipHistory(ctx: Context): List<String> {
        val raw = prefs(ctx).getString("clip_history", null) ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        for (part in raw.split(SEP)) {
            if (part.isEmpty()) continue
            try {
                out.add(String(android.util.Base64.decode(part, android.util.Base64.NO_WRAP), Charsets.UTF_8))
            } catch (e: Exception) { /* skip a corrupt entry */ }
        }
        return out
    }

    fun saveClipHistory(ctx: Context, items: List<String>) {
        val raw = items.joinToString(SEP) {
            android.util.Base64.encodeToString(it.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        }
        prefs(ctx).edit().putString("clip_history", raw).apply()
    }

    // ------------------------------------------------------------ learned words

    /** Learned word -> use count, from on-device learning. */
    fun learnedWords(ctx: Context): Map<String, Int> {
        val raw = prefs(ctx).getString("learned_words", null) ?: return emptyMap()
        if (raw.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, Int>()
        for (entry in raw.split(SEP)) {
            val parts = entry.split(FIELD_SEP)
            if (parts.size == 2) {
                val count = parts[1].toIntOrNull()
                if (count != null && parts[0].isNotEmpty()) out[parts[0]] = count
            }
        }
        return out
    }

    fun saveLearnedWords(ctx: Context, words: Map<String, Int>) {
        val raw = words.entries.joinToString(SEP) { "${it.key}$FIELD_SEP${it.value}" }
        prefs(ctx).edit().putString("learned_words", raw).apply()
    }
}
