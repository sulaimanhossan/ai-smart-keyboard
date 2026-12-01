package com.sulaimanhossan.aismartkeyboard

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * AI Smart Keyboard — a Bengali & English system keyboard.
 *
 * Four layouts (phonetic Bengali with an Avro-style composing engine, direct
 * Bengali characters, English QWERTY, symbols) plus a scrollable emoji panel
 * and a clipboard-history panel, all built programmatically. The toolbar
 * carries on-device suggestions that learn the user's own words, framework
 * SpeechRecognizer voice typing, clipboard history and settings.
 *
 * Design (v1.2): every label is set in the embedded Noto Sans Bengali
 * typefaces (see [Fonts]) on one geometry system — 54dp letter/kar rows,
 * a 44dp digit row, uniform 6dp gaps, 10dp corner radius — and the direct
 * layout drops its persistent digit row by default to stay at 7 rows.
 */
class AiKeyboardService : InputMethodService() {

    enum class Mode { PHONETIC, DIRECT, ENGLISH, SYMBOLS, EMOJI, CLIPBOARD }

    private enum class KeyKind { TEXT, PHONETIC, BACKSPACE, ENTER, SHIFT, SPACE, GLOBE, MODE, SYMBOLS, ABC }
    private data class KeySpec(
        val label: String,
        val kind: KeyKind,
        val value: String = "",
        val weight: Float = 1f,
        val special: Boolean = false,
        val letter: Boolean = false,
        val commitFirst: Boolean = false,
        val textSize: Float = 22f
    )

    private enum class StripState { HIDDEN, SUGGESTIONS, LISTENING }

    private data class Palette(
        val bg: Int, val keyBg: Int, val keyText: Int,
        val specialBg: Int, val specialText: Int,
        val accent: Int, val chipBg: Int, val stripText: Int
    )

    private val darkPalette = Palette(
        Color.rgb(11, 18, 32), Color.rgb(28, 42, 68), Color.rgb(242, 245, 250),
        Color.rgb(38, 54, 86), Color.rgb(210, 220, 238),
        Color.rgb(124, 77, 255), Color.rgb(21, 32, 54), Color.rgb(56, 225, 255)
    )
    private val lightPalette = Palette(
        Color.rgb(237, 240, 245), Color.WHITE, Color.rgb(22, 35, 59),
        Color.rgb(213, 220, 232), Color.rgb(40, 55, 80),
        Color.rgb(124, 77, 255), Color.WHITE, Color.rgb(11, 90, 120)
    )

    companion object {
        val BN_DIGITS = listOf("১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯", "০")
        val BN_VOWELS = listOf("অ", "আ", "ই", "ঈ", "উ", "ঊ", "ঋ", "এ", "ঐ", "ও", "ঔ")
        val BN_CONS1 = listOf("ক", "খ", "গ", "ঘ", "ঙ", "চ", "ছ", "জ", "ঝ", "ট")
        val BN_CONS2 = listOf("ঠ", "ড", "ঢ", "ণ", "ত", "থ", "দ", "ধ", "ন", "প")
        val BN_CONS3 = listOf("ফ", "ব", "ভ", "ম", "য", "র", "ল", "শ", "ষ")
        val BN_CONS4 = listOf("স", "হ", "ড়", "ঢ়", "য়", "ৎ", "ং", "ঃ", "ঁ")
        val BN_KAR = listOf("া", "ি", "ী", "ু", "ূ", "ৃ", "ে", "ৈ", "ো", "ৌ", "্")
        // ~120 common emojis: faces, hands, hearts, symbols, objects, food, nature.
        val EMOJIS = listOf(
            // faces
            "😀", "😁", "😂", "🤣", "😃", "😄", "😅", "😆",
            "😉", "😊", "😋", "😎", "😍", "😘", "🥰", "😗",
            "😙", "😚", "🙂", "🤗", "🤩", "🤔", "🤨", "😐",
            "😑", "😶", "🙄", "😏", "😣", "😥", "😮", "😪",
            "😴", "😌", "😛", "😜", "🤪", "😒", "😓", "😔",
            "😕", "😟", "☹️", "😖", "😞", "😤", "😢", "😭",
            "😱", "😳", "🥺", "😷", "🤒", "🤕",
            // hands
            "👍", "👎", "👏", "🙏", "🤲", "🤝", "👋", "✋",
            "👌", "✌️", "🤞", "🙌", "👊", "✊",
            // hearts
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
            "💔", "💖",
            // symbols & celebration
            "🔥", "✨", "⭐", "🌙", "☀️", "✅", "❌", "⚠️",
            "❓", "❗", "💯", "🎉",
            // objects & places
            "📱", "💡", "📖", "🕌", "📚", "✏️", "💰", "🏆",
            "🎁", "🚂", "🚌", "✈️", "🏏", "⚽",
            // food
            "🍚", "🍛", "🍗", "🐟", "🍎", "🍌", "🍇", "🍉",
            "☕", "🍵",
            // nature & animals
            "🐅", "🐄", "🐐", "🐓", "🐈", "🌹", "🌺", "🌴",
            "🌾", "🌧️"
        )
    }

    private var mode: Mode = Mode.PHONETIC
    private var prevMode: Mode = Mode.PHONETIC
    private var shiftState = 0 // 0 off, 1 one-shot shift, 2 caps lock
    private var lastShiftTapMs = 0L

    private val buffer = StringBuilder()       // phonetic Latin composing buffer
    private val currentWord = StringBuilder()  // word being typed in TEXT modes
    private var lastWord = ""

    private var dark = true
    private var numberRow = true
    private var numberRowDirect = false
    private val palette: Palette get() = if (dark) darkPalette else lightPalette

    private var suggestionsOn = false
    private var stripState = StripState.HIDDEN
    private var learnedCounts: Map<String, Int> = emptyMap()
    private var listeningText = ""
    private var stripContainer: LinearLayout? = null
    private var expandRow: LinearLayout? = null
    private var expandBtn: Button? = null
    private var expanded = false

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    private val repeatHandler = Handler(Looper.getMainLooper())
    private val repeatRunnable = object : Runnable {
        override fun run() {
            doBackspace()
            repeatHandler.postDelayed(this, 55)
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate() {
        super.onCreate()
        reloadPrefs()
        mode = if (Prefs.defaultBnMode(this) == "direct") Mode.DIRECT else Mode.PHONETIC
        prevMode = mode
    }

    override fun onCreateInputView(): View {
        reloadPrefs()
        if (mode == Mode.EMOJI || mode == Mode.CLIPBOARD) mode = prevMode
        return buildAll()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        reloadPrefs()
        captureClipboard()
        if (mode == Mode.EMOJI || mode == Mode.CLIPBOARD) mode = prevMode
        setInputView(buildAll())
    }

    override fun onFinishInput() {
        stopVoice()
        repeatHandler.removeCallbacks(repeatRunnable)
        super.onFinishInput()
    }

    override fun onDestroy() {
        stopVoice()
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    private fun reloadPrefs() {
        dark = Prefs.darkTheme(this)
        numberRow = Prefs.numberRow(this)
        numberRowDirect = Prefs.numberRowDirect(this)
        learnedCounts = Prefs.learnedWords(this)
    }

    private fun refresh() {
        setInputView(buildAll())
    }

    // ------------------------------------------------------------------ view building

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()
    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // One geometry system for the whole keyboard: letter/kar rows 54dp,
    // the (optional) digit row 44dp, uniform 6dp gaps, 10dp corner radius.
    private fun keyHeight(): Int = dp(if (isLandscape()) 40 else 54)
    private fun digitRowHeight(): Int = dp(if (isLandscape()) 34 else 44)

    private fun rounded(color: Int, radiusDp: Int = 10): GradientDrawable {
        val d = GradientDrawable()
        d.shape = GradientDrawable.RECTANGLE
        d.cornerRadius = dp(radiusDp).toFloat()
        d.setColor(color)
        return d
    }

    private fun buildAll(): View {
        val p = palette
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(p.bg)
        root.setPadding(dp(2), dp(4), dp(2), dp(6))

        root.addView(buildToolbar())

        expandRow = buildExpandRow()
        expandRow?.visibility = if (expanded) View.VISIBLE else View.GONE
        root.addView(expandRow)

        val strip = LinearLayout(this)
        strip.orientation = LinearLayout.HORIZONTAL
        strip.setPadding(dp(4), dp(2), dp(4), dp(2))
        stripContainer = strip
        root.addView(strip)
        renderStrip()

        when (mode) {
            Mode.EMOJI -> {
                // Scrollable emoji grid; the control row stays fixed below it.
                val scroll = ScrollView(this)
                val grid = LinearLayout(this)
                grid.orientation = LinearLayout.VERTICAL
                for (row in emojiGridRows()) grid.addView(buildRow(row, keyHeight()))
                scroll.addView(grid)
                scroll.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, keyHeight() * 3 + dp(12)
                )
                root.addView(scroll)
                root.addView(buildRow(emojiControlRow(), keyHeight()))
            }
            Mode.CLIPBOARD -> root.addView(buildClipboardPanel())
            else -> {
                val rows = when (mode) {
                    Mode.PHONETIC -> phoneticRows()
                    Mode.DIRECT -> directRows()
                    Mode.ENGLISH -> englishRows()
                    Mode.SYMBOLS -> symbolsRows()
                    else -> phoneticRows() // EMOJI / CLIPBOARD handled above
                }
                for ((i, row) in rows.withIndex()) {
                    // Only the first row can be a digit row, and only where
                    // that layout's number-row setting is on (the symbols
                    // layout always opens with its digit row).
                    val isDigitRow = i == 0 && when (mode) {
                        Mode.PHONETIC, Mode.ENGLISH -> numberRow
                        Mode.DIRECT -> numberRowDirect
                        Mode.SYMBOLS -> true
                        else -> false
                    }
                    root.addView(buildRow(row, if (isDigitRow) digitRowHeight() else keyHeight()))
                }
            }
        }
        return root
    }

    private fun buildRow(specs: List<KeySpec>, heightPx: Int): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
        lp.topMargin = dp(6)
        row.layoutParams = lp
        row.setPadding(dp(2), 0, dp(2), 0)
        for (spec in specs) row.addView(makeKey(spec, heightPx))
        return row
    }

    private fun makeKey(spec: KeySpec, heightPx: Int): Button {
        val p = palette
        val b = Button(this)
        b.text = spec.label
        b.textSize = spec.textSize
        b.typeface = if (spec.special) Fonts.medium(this) else Fonts.regular(this)
        b.setSingleLine(true)
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(0, 0, 0, 0)
        val activeShift = spec.kind == KeyKind.SHIFT && shiftState > 0
        val activeAi = false
        when {
            activeShift -> {
                b.background = rounded(p.accent)
                b.setTextColor(Color.WHITE)
            }
            spec.special -> {
                b.background = rounded(p.specialBg)
                b.setTextColor(p.specialText)
            }
            else -> {
                b.background = rounded(p.keyBg)
                b.setTextColor(p.keyText)
            }
        }
        if (activeAi) { /* placeholder, AI button lives in the toolbar */ }
        val lp = LinearLayout.LayoutParams(0, heightPx, spec.weight)
        lp.leftMargin = dp(3)
        lp.rightMargin = dp(3)
        b.layoutParams = lp
        when (spec.kind) {
            KeyKind.BACKSPACE -> {
                b.setOnClickListener { doBackspace() }
                b.setOnLongClickListener {
                    repeatHandler.post(repeatRunnable)
                    true
                }
                b.setOnTouchListener { _, ev ->
                    if (ev.action == MotionEvent.ACTION_UP || ev.action == MotionEvent.ACTION_CANCEL) {
                        repeatHandler.removeCallbacks(repeatRunnable)
                    }
                    false
                }
            }
            KeyKind.SPACE -> {
                b.setOnClickListener { onKey(spec) }
                b.setOnLongClickListener {
                    val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                    true
                }
            }
            else -> b.setOnClickListener { onKey(spec) }
        }
        return b
    }

    private fun toolbarButton(label: String, size: Float = 17f): Button {
        val p = palette
        val b = Button(this)
        b.text = label
        b.textSize = size
        b.typeface = Fonts.medium(this)
        b.setSingleLine(true)
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(0, 0, 0, 0)
        b.background = rounded(p.specialBg)
        b.setTextColor(p.specialText)
        val lp = LinearLayout.LayoutParams(0, dp(if (isLandscape()) 38 else 44), 1f)
        lp.leftMargin = dp(3)
        lp.rightMargin = dp(3)
        b.layoutParams = lp
        return b
    }

    private fun buildToolbar(): LinearLayout {
        val p = palette
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(2), 0, dp(2), 0)

        val ai = toolbarButton("AI ✦", 15f)
        if (suggestionsOn) {
            ai.background = rounded(p.accent)
            ai.setTextColor(Color.WHITE)
        }
        ai.setOnClickListener {
            tick()
            suggestionsOn = !suggestionsOn
            stripState = if (suggestionsOn) StripState.SUGGESTIONS else StripState.HIDDEN
            refresh()
        }
        bar.addView(ai)

        val voice = toolbarButton("🎤")
        voice.setOnClickListener { tick(); startVoice() }
        bar.addView(voice)

        val emoji = toolbarButton("😊")
        emoji.setOnClickListener {
            tick()
            commitBufferIfPhonetic()
            if (mode != Mode.EMOJI) {
                prevMode = mode
                mode = Mode.EMOJI
                refresh()
            }
        }
        bar.addView(emoji)

        val clip = toolbarButton("📋")
        clip.setOnClickListener { tick(); openClipboardPanel() }
        bar.addView(clip)

        val settings = toolbarButton("⚙")
        settings.setOnClickListener {
            tick()
            val intent = Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }
        bar.addView(settings)

        val exp = toolbarButton(if (expanded) "−" else "+", 20f)
        expandBtn = exp
        exp.setOnClickListener {
            tick()
            expanded = !expanded
            expandRow?.visibility = if (expanded) View.VISIBLE else View.GONE
            expandBtn?.text = if (expanded) "−" else "+"
        }
        bar.addView(exp)
        return bar
    }

    private fun buildExpandRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.setPadding(dp(2), dp(4), dp(2), 0)
        val translate = toolbarButton("🌐 অনুবাদ", 15f)
        translate.setOnClickListener {
            tick()
            toast("ক্লাউড AI অনুবাদ চালু করতে সেটআপ লাগবে — এখনো চালু হয়নি")
        }
        row.addView(translate)
        val theme = toolbarButton(if (dark) "☀️ লাইট থিম" else "🌙 ডার্ক থিম", 15f)
        theme.setOnClickListener {
            tick()
            dark = !dark
            Prefs.setDarkTheme(this, dark)
            refresh()
        }
        row.addView(theme)
        return row
    }

    // ------------------------------------------------------------------ suggestion strip

    private fun renderStrip() {
        val container = stripContainer ?: return
        container.removeAllViews()
        var state = stripState
        if (state == StripState.SUGGESTIONS && !suggestionsOn) state = StripState.HIDDEN
        if (state == StripState.HIDDEN) {
            container.visibility = View.GONE
            return
        }
        container.visibility = View.VISIBLE
        val p = palette
        when (state) {
            StripState.SUGGESTIONS -> {
                val bengali = mode == Mode.PHONETIC || mode == Mode.DIRECT
                val prefix = when (mode) {
                    Mode.PHONETIC ->
                        if (buffer.isNotEmpty()) PhoneticEngine.transliterate(buffer.toString()) else ""
                    else -> currentWord.toString()
                }
                for (word in Suggestions.forContext(bengali, lastWord, prefix, learnedCounts)) {
                    container.addView(chip(word) { applySuggestion(word) })
                }
            }
            StripState.LISTENING -> {
                val tv = TextView(this)
                tv.text = if (listeningText.isEmpty()) "🎤 শুনছি… বলুন" else "🎤 $listeningText"
                tv.textSize = 16f
                tv.typeface = Fonts.regular(this)
                tv.setTextColor(p.stripText)
                tv.setPadding(dp(8), dp(8), dp(8), dp(8))
                container.addView(tv)
            }
            StripState.HIDDEN -> { /* handled above */ }
        }
    }

    private fun chip(text: String, onClick: () -> Unit): Button {
        val p = palette
        val b = Button(this)
        b.text = text
        b.textSize = 16f
        b.typeface = Fonts.medium(this)
        b.setSingleLine(true)
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setPadding(dp(10), 0, dp(10), 0)
        b.background = rounded(p.chipBg, 16)
        b.setTextColor(p.keyText)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(if (isLandscape()) 32 else 38)
        )
        lp.leftMargin = dp(3)
        lp.rightMargin = dp(3)
        b.layoutParams = lp
        b.setOnClickListener { tick(); onClick() }
        return b
    }

    private fun applySuggestion(word: String) {
        val ic = currentInputConnection ?: return
        if (mode == Mode.PHONETIC) {
            if (buffer.isNotEmpty()) {
                ic.setComposingText("", 1)
                buffer.setLength(0)
            }
        } else if (currentWord.isNotEmpty()) {
            ic.deleteSurroundingText(currentWord.length, 0)
            currentWord.setLength(0)
        }
        ic.commitText("$word ", 1)
        lastWord = word
        learn(word)
        if (stripState == StripState.SUGGESTIONS) renderStrip()
    }

    // ------------------------------------------------------------------ layouts

    private fun cased(c: Char): String =
        if (shiftState > 0) c.uppercaseChar().toString() else c.toString()

    private fun letterRow(chars: String, phonetic: Boolean): List<KeySpec> =
        chars.map { ch ->
            val label = cased(ch)
            if (phonetic) KeySpec(label, KeyKind.PHONETIC, value = label, letter = true)
            else KeySpec(label, KeyKind.TEXT, value = label, letter = true)
        }

    private fun shiftKey(): KeySpec =
        KeySpec(if (shiftState == 2) "⇪" else "⇧", KeyKind.SHIFT, weight = 1.5f, special = true, textSize = 19f)

    private fun backspaceKey(w: Float = 1.5f, size: Float = 19f): KeySpec =
        KeySpec("⌫", KeyKind.BACKSPACE, weight = w, special = true, textSize = size)

    private fun bottomRow(modeLabel: String, period: String): List<KeySpec> {
        val commitFirst = mode == Mode.PHONETIC
        return listOf(
            KeySpec("🌐", KeyKind.GLOBE, weight = 1.1f, special = true, textSize = 16f),
            KeySpec(modeLabel, KeyKind.MODE, weight = 1.3f, special = true, textSize = 15f),
            KeySpec("?123", KeyKind.SYMBOLS, weight = 1.1f, special = true, textSize = 15f),
            KeySpec(",", KeyKind.TEXT, value = ",", weight = 0.8f, commitFirst = commitFirst, textSize = 17f),
            KeySpec("", KeyKind.SPACE, weight = 4.2f),
            KeySpec(period, KeyKind.TEXT, value = period, weight = 0.8f, commitFirst = commitFirst, textSize = 17f),
            backspaceKey(1.3f, 17f),
            KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
        )
    }

    private fun phoneticRows(): List<List<KeySpec>> {
        val rows = ArrayList<List<KeySpec>>()
        if (numberRow) {
            rows.add(BN_DIGITS.map { KeySpec(it, KeyKind.TEXT, value = it, commitFirst = true, textSize = 18f) })
        }
        rows.add(letterRow("qwertyuiop", phonetic = true))
        rows.add(letterRow("asdfghjkl", phonetic = true))
        rows.add(listOf(shiftKey()) + letterRow("zxcvbnm", phonetic = true) + listOf(backspaceKey()))
        rows.add(bottomRow("বাংলা", "।"))
        return rows
    }

    private fun directRows(): List<List<KeySpec>> {
        fun textRow(chars: List<String>, size: Float = 22f): List<KeySpec> =
            chars.map { KeySpec(it, KeyKind.TEXT, value = it, letter = true, textSize = size) }
        val rows = ArrayList<List<KeySpec>>()
        // No persistent digit row by default (7 rows stay roomy); Bengali
        // digits live in the ?123 layout, and Settings can bring the row back.
        if (numberRowDirect) rows.add(textRow(BN_DIGITS, 18f))
        rows.add(textRow(BN_VOWELS))
        rows.add(textRow(BN_CONS1))
        rows.add(textRow(BN_CONS2))
        rows.add(textRow(BN_CONS3))
        // ং ঃ ঁ are combining signs: render them enlarged like the kar row so
        // they read as clear marks, not specks (see BN_KAR below).
        rows.add(BN_CONS4.map { ch ->
            val sign = ch == "ং" || ch == "ঃ" || ch == "ঁ"
            KeySpec(ch, KeyKind.TEXT, value = ch, letter = true, textSize = if (sign) 25f else 22f)
        })
        rows.add(textRow(BN_KAR, 26f))
        rows.add(bottomRow("EN", "।"))
        return rows
    }

    private fun englishRows(): List<List<KeySpec>> {
        val rows = ArrayList<List<KeySpec>>()
        if (numberRow) {
            rows.add("1234567890".map { KeySpec(it.toString(), KeyKind.TEXT, value = it.toString(), textSize = 18f) })
        }
        rows.add(letterRow("qwertyuiop", phonetic = false))
        rows.add(letterRow("asdfghjkl", phonetic = false))
        rows.add(listOf(shiftKey()) + letterRow("zxcvbnm", phonetic = false) + listOf(backspaceKey()))
        rows.add(bottomRow("বাংলা", "."))
        return rows
    }

    private fun symbolsRows(): List<List<KeySpec>> {
        fun symRow(chars: List<String>): List<KeySpec> =
            chars.map { KeySpec(it, KeyKind.TEXT, value = it, textSize = 20f) }
        return listOf(
            symRow("1234567890".map { it.toString() }).map { it.copy(textSize = 18f) },
            symRow(listOf("!", "@", "#", "\$", "%", "^", "&", "*", "(", ")")),
            symRow(listOf("-", "=", "+", "/", "\\", "|", "_", "~", "`", ":")),
            symRow(listOf(";", "'", "\"", ",", ".", "?", "<", ">", "৳")),
            listOf(
                KeySpec("ABC", KeyKind.ABC, weight = 1.6f, special = true, textSize = 15f),
                KeySpec("", KeyKind.SPACE, weight = 4.2f),
                backspaceKey(1.3f, 17f),
                KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
            )
        )
    }

    private fun emojiGridRows(): List<List<KeySpec>> =
        EMOJIS.chunked(8).map { chunk ->
            chunk.map { KeySpec(it, KeyKind.TEXT, value = it, textSize = 24f) }
        }

    private fun emojiControlRow(): List<KeySpec> = listOf(
        KeySpec("ABC", KeyKind.ABC, weight = 1.6f, special = true, textSize = 15f),
        backspaceKey(1.3f, 17f),
        KeySpec("", KeyKind.SPACE, weight = 4.2f),
        KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
    )

    // ------------------------------------------------------------------ key actions

    private fun onKey(spec: KeySpec) {
        tick()
        when (spec.kind) {
            KeyKind.TEXT -> handleText(spec)
            KeyKind.PHONETIC -> {
                buffer.append(spec.value)
                refreshComposing()
                if (stripState == StripState.SUGGESTIONS) renderStrip()
            }
            KeyKind.SPACE -> onSpace()
            KeyKind.ENTER -> onEnter()
            KeyKind.SHIFT -> onShift()
            KeyKind.GLOBE -> {
                commitBufferIfPhonetic()
                mode = when (mode) {
                    Mode.PHONETIC -> Mode.DIRECT
                    Mode.DIRECT -> Mode.ENGLISH
                    Mode.ENGLISH -> Mode.PHONETIC
                    else -> prevMode
                }
                shiftState = 0
                refresh()
            }
            KeyKind.MODE -> {
                commitBufferIfPhonetic()
                mode = when (mode) {
                    Mode.PHONETIC -> Mode.DIRECT
                    Mode.DIRECT -> Mode.ENGLISH
                    Mode.ENGLISH ->
                        if (Prefs.defaultBnMode(this) == "direct") Mode.DIRECT else Mode.PHONETIC
                    else -> prevMode
                }
                shiftState = 0
                refresh()
            }
            KeyKind.SYMBOLS -> {
                commitBufferIfPhonetic()
                prevMode = mode
                mode = Mode.SYMBOLS
                refresh()
            }
            KeyKind.ABC -> {
                mode = prevMode
                refresh()
            }
            KeyKind.BACKSPACE -> doBackspace() // normally wired separately; fallback
        }
    }

    private fun handleText(spec: KeySpec) {
        if (mode == Mode.PHONETIC && spec.commitFirst) commitBuffer()
        commitText(spec.value)
        if (spec.letter) {
            currentWord.append(spec.value)
            if (stripState == StripState.SUGGESTIONS) renderStrip()
            if (mode == Mode.ENGLISH && shiftState == 1) {
                shiftState = 0
                refresh()
            }
        } else if (spec.value == " " || (spec.value.length == 1 && !spec.value[0].isLetterOrDigit())) {
            endWord()
        }
    }

    private fun onSpace() {
        if (mode == Mode.PHONETIC) commitBuffer()
        commitText(" ")
        endWord()
    }

    private fun onEnter() {
        commitBufferIfPhonetic()
        val ic = currentInputConnection ?: return
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        currentWord.setLength(0)
    }

    private fun onShift() {
        val now = System.currentTimeMillis()
        shiftState = when (shiftState) {
            0 -> 1
            1 -> if (now - lastShiftTapMs < 350) 2 else 0
            else -> 0
        }
        lastShiftTapMs = now
        refresh()
    }

    private fun doBackspace() {
        val ic = currentInputConnection ?: return
        if (mode == Mode.PHONETIC && buffer.isNotEmpty()) {
            buffer.deleteCharAt(buffer.length - 1)
            if (buffer.isEmpty()) {
                ic.setComposingText("", 1)
            } else {
                refreshComposing()
            }
            if (stripState == StripState.SUGGESTIONS) renderStrip()
            return
        }
        ic.deleteSurroundingText(1, 0)
        if (currentWord.isNotEmpty()) {
            currentWord.deleteCharAt(currentWord.length - 1)
            if (stripState == StripState.SUGGESTIONS) renderStrip()
        } else if (lastWord.isNotEmpty()) {
            lastWord = ""
            if (stripState == StripState.SUGGESTIONS) renderStrip()
        }
    }

    private fun endWord() {
        if (currentWord.isNotEmpty()) {
            val word = currentWord.toString()
            lastWord = word
            learn(word)
            currentWord.setLength(0)
        }
        if (stripState == StripState.SUGGESTIONS) renderStrip()
    }

    /** Counts a committed word into the on-device learned frequency map. */
    private fun learn(word: String) {
        val updated = WordLearner.record(learnedCounts, word)
        if (updated != learnedCounts) {
            learnedCounts = updated
            Prefs.saveLearnedWords(this, updated)
        }
    }

    // ------------------------------------------------------------------ composing / commit helpers

    private fun commitText(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun refreshComposing() {
        val ic = currentInputConnection ?: return
        ic.setComposingText(PhoneticEngine.transliterate(buffer.toString()), 1)
    }

    private fun commitBufferIfPhonetic() {
        if (mode == Mode.PHONETIC) commitBuffer()
    }

    private fun commitBuffer() {
        if (buffer.isEmpty()) return
        val ic = currentInputConnection ?: return
        val bn = PhoneticEngine.transliterate(buffer.toString())
        ic.setComposingText(bn, 1)
        ic.finishComposingText()
        buffer.setLength(0)
        lastWord = bn
        learn(bn)
        if (stripState == StripState.SUGGESTIONS) renderStrip()
    }

    // ------------------------------------------------------------------ clipboard

    /**
     * Reads the current primary clip and pushes it into the stored history.
     * Called when the keyboard opens and when the panel opens — the moments
     * the IME window has focus and clipboard reads are allowed. All failures
     * (no clip, non-text clip, platform restriction) are ignored quietly.
     */
    private fun captureClipboard() {
        try {
            val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(this)?.toString() ?: return
            if (text.isBlank()) return
            val history = Prefs.clipHistory(this)
            val updated = ClipHistory.push(history, text)
            if (updated != history) Prefs.saveClipHistory(this, updated)
        } catch (e: Exception) { /* clipboard access is best-effort */ }
    }

    private fun openClipboardPanel() {
        commitBufferIfPhonetic()
        captureClipboard()
        if (mode != Mode.CLIPBOARD) {
            if (mode != Mode.EMOJI) prevMode = mode
            mode = Mode.CLIPBOARD
        }
        refresh()
    }

    private fun buildClipboardPanel(): View {
        val p = palette
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL

        val history = Prefs.clipHistory(this)
        val scroll = ScrollView(this)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(4), dp(2), dp(4), dp(2))
        if (history.isEmpty()) {
            val empty = TextView(this)
            empty.text = "ক্লিপবোর্ড খালি"
            empty.textSize = 16f
            empty.typeface = Fonts.regular(this)
            empty.setTextColor(p.specialText)
            empty.setPadding(dp(8), dp(16), dp(8), dp(16))
            list.addView(empty)
        } else {
            for (item in history) {
                list.addView(clipboardItem(item))
            }
            val clear = Button(this)
            clear.text = "🗑 মুছে ফেলো"
            clear.textSize = 15f
            clear.typeface = Fonts.medium(this)
            clear.setSingleLine(true)
            clear.isAllCaps = false
            clear.minWidth = 0
            clear.minimumWidth = 0
            clear.background = rounded(p.specialBg)
            clear.setTextColor(p.specialText)
            val clp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(if (isLandscape()) 36 else 42)
            )
            clp.topMargin = dp(6)
            clear.layoutParams = clp
            clear.setOnClickListener {
                tick()
                Prefs.saveClipHistory(this, emptyList())
                refresh()
            }
            list.addView(clear)
        }
        scroll.addView(list)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, keyHeight() * 3 + dp(12)
        )
        panel.addView(scroll)
        panel.addView(buildRow(emojiControlRow(), keyHeight()))
        return panel
    }

    private fun clipboardItem(text: String): Button {
        val p = palette
        val b = Button(this)
        b.text = text.replace('\n', ' ')
        b.textSize = 15f
        b.typeface = Fonts.regular(this)
        b.isAllCaps = false
        b.minWidth = 0
        b.minimumWidth = 0
        b.setSingleLine(false)
        b.maxLines = 2
        b.ellipsize = android.text.TextUtils.TruncateAt.END
        b.gravity = android.view.Gravity.START or android.view.Gravity.CENTER_VERTICAL
        b.setPadding(dp(12), 0, dp(12), 0)
        b.background = rounded(p.chipBg, 10)
        b.setTextColor(p.keyText)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(if (isLandscape()) 40 else 48)
        )
        lp.topMargin = dp(3)
        lp.bottomMargin = dp(3)
        b.layoutParams = lp
        b.setOnClickListener {
            tick()
            commitText(text)
            currentWord.setLength(0)
            lastWord = text.trim().split(" ").lastOrNull() ?: ""
            mode = prevMode
            refresh()
        }
        return b
    }

    // ------------------------------------------------------------------ voice typing

    private fun startVoice() {
        if (listening) {
            recognizer?.stopListening()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("ভয়েস টাইপিংয়ের জন্য মাইকের অনুমতি লাগবে — অ্যাপ খুলে অনুমতি দিন")
            val intent = Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            toast("এই ফোনে ভয়েস টাইপিং সাপোর্ট নেই")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(recognitionListener)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn_BD")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            listening = true
            listeningText = ""
            stripState = StripState.LISTENING
            renderStrip()
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            listening = false
            toast("ভয়েস টাইপিং চালু করা গেল না")
        }
    }

    private fun stopVoice() {
        if (listening) {
            try {
                recognizer?.stopListening()
            } catch (e: Exception) { /* already stopped */ }
            listening = false
        }
    }

    private fun afterVoice() {
        listening = false
        if (stripState == StripState.LISTENING) {
            stripState = if (suggestionsOn) StripState.SUGGESTIONS else StripState.HIDDEN
            renderStrip()
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onError(error: Int) {
            afterVoice()
            toast("শোনা যায়নি — আবার চেষ্টা করুন")
        }

        override fun onResults(results: Bundle?) {
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            afterVoice()
            if (!text.isNullOrBlank()) {
                commitBufferIfPhonetic()
                commitText(text)
                lastWord = text.trim().split(" ").lastOrNull() ?: ""
                currentWord.setLength(0)
                if (stripState == StripState.SUGGESTIONS) renderStrip()
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (text != null && stripState == StripState.LISTENING) {
                listeningText = text
                renderStrip()
            }
        }
    }

    // ------------------------------------------------------------------ misc

    private fun tick() {
        if (!Prefs.vibrate(this)) return
        try {
            val v = getSystemService(VIBRATOR_SERVICE) as? Vibrator ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(12)
            }
        } catch (e: Exception) { /* vibration is best-effort */ }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
