package com.sulaimanhossan.aismartkeyboard

import android.content.Context
import android.graphics.Typeface

/**
 * Embedded Bengali typefaces (assets/fonts: Noto Sans Bengali). Key labels,
 * toolbar buttons, suggestion chips and panel text always use these — never
 * the device default font, whose Bengali glyphs vary wildly between phones
 * and render combining signs inconsistently.
 *
 * Noto Sans Bengali also carries clean Latin glyphs, so one family covers
 * the Bengali, phonetic and English layouts alike. Glyphs it lacks (emoji,
 * ⌫, ⇧, 🌐 …) fall back to the system font per-glyph, as before.
 */
object Fonts {

    @Volatile private var regularTf: Typeface? = null
    @Volatile private var mediumTf: Typeface? = null

    fun regular(ctx: Context): Typeface {
        regularTf?.let { return it }
        return synchronized(this) {
            regularTf ?: Typeface.createFromAsset(
                ctx.assets, "fonts/NotoSansBengali-Regular.ttf"
            ).also { regularTf = it }
        }
    }

    fun medium(ctx: Context): Typeface {
        mediumTf?.let { return it }
        return synchronized(this) {
            mediumTf ?: Typeface.createFromAsset(
                ctx.assets, "fonts/NotoSansBengali-Medium.ttf"
            ).also { mediumTf = it }
        }
    }
}
