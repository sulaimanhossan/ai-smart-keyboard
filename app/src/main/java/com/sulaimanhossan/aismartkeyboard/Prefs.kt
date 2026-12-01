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

    fun vibrate(ctx: Context): Boolean = prefs(ctx).getBoolean("vibrate", true)
    fun setVibrate(ctx: Context, v: Boolean) =
        prefs(ctx).edit().putBoolean("vibrate", v).apply()

    /** "phonetic" or "direct" — the Bengali mode the keyboard opens in. */
    fun defaultBnMode(ctx: Context): String = prefs(ctx).getString("bn_mode", "phonetic") ?: "phonetic"
    fun setDefaultBnMode(ctx: Context, v: String) =
        prefs(ctx).edit().putString("bn_mode", v).apply()
}
