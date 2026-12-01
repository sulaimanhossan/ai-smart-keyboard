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
import android.widget.TextView
import android.widget.Toast

/**
 * AI Smart Keyboard — a Bengali & English system keyboard.
 *
 * Four layouts (phonetic Bengali with an Avro-style composing engine, direct
 * Bengali characters, English QWERTY, symbols) plus an emoji panel, all built
 * programmatically. The toolbar carries on-device next-word suggestions,
 * framework SpeechRecognizer voice typing, a clipboard chip and settings.
 */
class AiKeyboardService : InputMethodService() {

    enum class Mode { PHONETIC, DIRECT, ENGLISH, SYMBOLS, EMOJI }

    private enum class KeyKind { TEXT, PHONETIC, BACKSPACE, ENTER, SHIFT, SPACE, GLOBE, MODE, SYMBOLS, ABC }
    private data class KeySpec(
        val label: String,
        val kind: KeyKind,
        val value: String = "",
        val weight: Float = 1f,
        val special: Boolean = false,
        val letter: Boolean = false,
        val commitFirst: Boolean = false,
        val textSize: Float = 19f
    )

    private enum class StripState { HIDDEN, SUGGESTIONS, CLIPBOARD, LISTENING }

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
        val EMOJIS = listOf(
            "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
            "🤔", "😴", "😢", "😭", "😡", "👍", "🙏", "❤️",
            "💔", "🔥", "🎉", "✨", "🌙", "☀️", "⭐", "🍚",
            "🐅", "🏏", "🚂", "🚌", "✈️", "📱", "💡", "✅",
            "❌", "⚠️", "😷", "🥰", "😅", "🤲", "🕌", "📖"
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
    private val palette: Palette get() = if (dark) darkPalette else lightPalette

    private var suggestionsOn = false
    private var stripState = StripState.HIDDEN
    private var clipText = ""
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
        if (mode == Mode.EMOJI) mode = prevMode
        return buildAll()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        reloadPrefs()
        if (mode == Mode.EMOJI) mode = prevMode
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
    }

    private fun refresh() {
        setInputView(buildAll())
    }

    // ------------------------------------------------------------------ view building

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()
    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun keyHeight(): Int = dp(if (isLandscape()) 42 else 56)
    private fun smallRowHeight(): Int = dp(if (isLandscape()) 34 else 44)

    private fun rounded(color: Int, radiusDp: Int = 8): GradientDrawable {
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

        val rows = when (mode) {
            Mode.PHONETIC -> phoneticRows()
            Mode.DIRECT -> directRows()
            Mode.ENGLISH -> englishRows()
            Mode.SYMBOLS -> symbolsRows()
            Mode.EMOJI -> emojiRows()
        }
        for ((i, row) in rows.withIndex()) {
            val h = if (mode != Mode.EMOJI && i == 0 && row.size >= 10 && mode != Mode.DIRECT &&
                (numberRow || mode == Mode.SYMBOLS) && row.all { it.kind == KeyKind.TEXT }
            ) smallRowHeight() else keyHeight()
            root.addView(buildRow(row, h))
        }
        return root
    }

    private fun buildRow(specs: List<KeySpec>, heightPx: Int): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx)
        lp.topMargin = dp(5)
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

        val ai = toolbarButton("AI ✦", 14f)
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
        clip.setOnClickListener { tick(); showClipboard() }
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
        val translate = toolbarButton("🌐 অনুবাদ", 14f)
        translate.setOnClickListener {
            tick()
            toast("ক্লাউড AI অনুবাদ চালু করতে সেটআপ লাগবে — এখনো চালু হয়নি")
        }
        row.addView(translate)
        val theme = toolbarButton(if (dark) "☀️ লাইট থিম" else "🌙 ডার্ক থিম", 14f)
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
                for (word in Suggestions.forContext(bengali, lastWord)) {
                    container.addView(chip(word) { applySuggestion(word) })
                }
            }
            StripState.CLIPBOARD -> {
                val label = TextView(this)
                label.text = "ক্লিপবোর্ড:"
                label.textSize = 13f
                label.setTextColor(p.specialText)
                label.setPadding(dp(4), dp(8), dp(4), 0)
                container.addView(label)
                val shown = if (clipText.length > 60) clipText.substring(0, 60) + "…" else clipText
                container.addView(chip(shown) {
                    commitBufferIfPhonetic()
                    commitText(clipText)
                    currentWord.setLength(0)
                    stripState = if (suggestionsOn) StripState.SUGGESTIONS else StripState.HIDDEN
                    renderStrip()
                })
            }
            StripState.LISTENING -> {
                val tv = TextView(this)
                tv.text = if (listeningText.isEmpty()) "🎤 শুনছি… বলুন" else "🎤 $listeningText"
                tv.textSize = 15f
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
        b.textSize = 15f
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
        KeySpec(if (shiftState == 2) "⇪" else "⇧", KeyKind.SHIFT, weight = 1.5f, special = true, textSize = 17f)

    private fun backspaceKey(w: Float = 1.5f): KeySpec =
        KeySpec("⌫", KeyKind.BACKSPACE, weight = w, special = true, textSize = 17f)

    private fun bottomRow(modeLabel: String, period: String): List<KeySpec> {
        val commitFirst = mode == Mode.PHONETIC
        return listOf(
            KeySpec("🌐", KeyKind.GLOBE, weight = 1.1f, special = true, textSize = 15f),
            KeySpec(modeLabel, KeyKind.MODE, weight = 1.3f, special = true, textSize = 14f),
            KeySpec("?123", KeyKind.SYMBOLS, weight = 1.1f, special = true, textSize = 14f),
            KeySpec(",", KeyKind.TEXT, value = ",", weight = 0.8f, commitFirst = commitFirst),
            KeySpec("", KeyKind.SPACE, weight = 4.2f),
            KeySpec(period, KeyKind.TEXT, value = period, weight = 0.8f, commitFirst = commitFirst),
            backspaceKey(1.3f),
            KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
        )
    }

    private fun phoneticRows(): List<List<KeySpec>> {
        val rows = ArrayList<List<KeySpec>>()
        if (numberRow) {
            rows.add(BN_DIGITS.map { KeySpec(it, KeyKind.TEXT, value = it, commitFirst = true, textSize = 17f) })
        }
        rows.add(letterRow("qwertyuiop", phonetic = true))
        rows.add(letterRow("asdfghjkl", phonetic = true))
        rows.add(listOf(shiftKey()) + letterRow("zxcvbnm", phonetic = true) + listOf(backspaceKey()))
        rows.add(bottomRow("বাংলা", "।"))
        return rows
    }

    private fun directRows(): List<List<KeySpec>> {
        fun textRow(chars: List<String>, size: Float = 19f): List<KeySpec> =
            chars.map { KeySpec(it, KeyKind.TEXT, value = it, letter = true, textSize = size) }
        return listOf(
            textRow(BN_DIGITS, 17f),
            textRow(BN_VOWELS, 18f),
            textRow(BN_CONS1),
            textRow(BN_CONS2),
            textRow(BN_CONS3),
            textRow(BN_CONS4),
            textRow(BN_KAR, 18f),
            bottomRow("EN", "।")
        )
    }

    private fun englishRows(): List<List<KeySpec>> {
        val rows = ArrayList<List<KeySpec>>()
        if (numberRow) {
            rows.add("1234567890".map { KeySpec(it.toString(), KeyKind.TEXT, value = it.toString(), textSize = 17f) })
        }
        rows.add(letterRow("qwertyuiop", phonetic = false))
        rows.add(letterRow("asdfghjkl", phonetic = false))
        rows.add(listOf(shiftKey()) + letterRow("zxcvbnm", phonetic = false) + listOf(backspaceKey()))
        rows.add(bottomRow("বাংলা", "."))
        return rows
    }

    private fun symbolsRows(): List<List<KeySpec>> {
        fun symRow(chars: List<String>): List<KeySpec> =
            chars.map { KeySpec(it, KeyKind.TEXT, value = it, textSize = 18f) }
        return listOf(
            symRow("1234567890".map { it.toString() }),
            symRow(listOf("!", "@", "#", "\$", "%", "^", "&", "*", "(", ")")),
            symRow(listOf("-", "=", "+", "/", "\\", "|", "_", "~", "`", ":")),
            symRow(listOf(";", "'", "\"", ",", ".", "?", "<", ">", "৳")),
            listOf(
                KeySpec("ABC", KeyKind.ABC, weight = 1.6f, special = true, textSize = 15f),
                KeySpec("", KeyKind.SPACE, weight = 4.2f),
                backspaceKey(1.3f),
                KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
            )
        )
    }

    private fun emojiRows(): List<List<KeySpec>> {
        val rows = ArrayList<List<KeySpec>>()
        for (chunk in EMOJIS.chunked(8)) {
            rows.add(chunk.map { KeySpec(it, KeyKind.TEXT, value = it, textSize = 22f) })
        }
        rows.add(
            listOf(
                KeySpec("ABC", KeyKind.ABC, weight = 1.6f, special = true, textSize = 15f),
                backspaceKey(1.3f),
                KeySpec("", KeyKind.SPACE, weight = 4.2f),
                KeySpec("⏎", KeyKind.ENTER, weight = 1.3f, special = true, textSize = 17f)
            )
        )
        return rows
    }

    // ------------------------------------------------------------------ key actions

    private fun onKey(spec: KeySpec) {
        tick()
        when (spec.kind) {
            KeyKind.TEXT -> handleText(spec)
            KeyKind.PHONETIC -> {
                buffer.append(spec.value)
                refreshComposing()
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
            return
        }
        ic.deleteSurroundingText(1, 0)
        if (currentWord.isNotEmpty()) {
            currentWord.deleteCharAt(currentWord.length - 1)
        } else if (lastWord.isNotEmpty()) {
            lastWord = ""
            if (stripState == StripState.SUGGESTIONS) renderStrip()
        }
    }

    private fun endWord() {
        if (currentWord.isNotEmpty()) {
            lastWord = currentWord.toString()
            currentWord.setLength(0)
        }
        if (stripState == StripState.SUGGESTIONS) renderStrip()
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
        if (stripState == StripState.SUGGESTIONS) renderStrip()
    }

    // ------------------------------------------------------------------ clipboard

    private fun showClipboard() {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()
        } else null
        if (text.isNullOrEmpty()) {
            toast("ক্লিপবোর্ড খালি")
        } else {
            clipText = text
            stripState = StripState.CLIPBOARD
            renderStrip()
        }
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
