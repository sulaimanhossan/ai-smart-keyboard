package com.sulaimanhossan.aismartkeyboard

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

/**
 * Settings screen. Every change is saved to SharedPreferences immediately;
 * the keyboard service reads them each time the keyboard opens.
 */
class SettingsActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "সেটিংস"

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(24), dp(24), dp(24), dp(24))

        val heading = TextView(this)
        heading.text = "AI Smart Keyboard — সেটিংস"
        heading.textSize = 20f
        heading.typeface = Fonts.medium(this)
        root.addView(heading)

        root.addView(sectionLabel("থিম"))
        val themeSwitch = Switch(this)
        themeSwitch.text = "ডার্ক থিম"
        themeSwitch.textSize = 16f
        themeSwitch.typeface = Fonts.regular(this)
        themeSwitch.isChecked = Prefs.darkTheme(this)
        themeSwitch.setOnCheckedChangeListener { _, checked -> Prefs.setDarkTheme(this, checked) }
        root.addView(themeSwitch, spaced())

        root.addView(sectionLabel("লেআউট"))
        val numberSwitch = Switch(this)
        numberSwitch.text = "নম্বর সারি (ইংরেজি ও ফোনেটিকে)"
        numberSwitch.textSize = 16f
        numberSwitch.typeface = Fonts.regular(this)
        numberSwitch.isChecked = Prefs.numberRow(this)
        numberSwitch.setOnCheckedChangeListener { _, checked -> Prefs.setNumberRow(this, checked) }
        root.addView(numberSwitch, spaced())

        val directNumberSwitch = Switch(this)
        directNumberSwitch.text = "সরাসরি বাংলা লেআউটে নম্বর সারি"
        directNumberSwitch.textSize = 16f
        directNumberSwitch.typeface = Fonts.regular(this)
        directNumberSwitch.isChecked = Prefs.numberRowDirect(this)
        directNumberSwitch.setOnCheckedChangeListener { _, checked ->
            Prefs.setNumberRowDirect(this, checked)
        }
        root.addView(directNumberSwitch, spaced())

        root.addView(sectionLabel("বাংলা লেখার ধরন (শুরুতে যেটা খুলবে)"))
        val group = RadioGroup(this)
        group.orientation = RadioGroup.VERTICAL
        val phoneticBtn = RadioButton(this)
        phoneticBtn.text = "ফোনেটিক (ami → আমি)"
        phoneticBtn.textSize = 16f
        phoneticBtn.typeface = Fonts.regular(this)
        val directBtn = RadioButton(this)
        directBtn.text = "সরাসরি বাংলা অক্ষর"
        directBtn.textSize = 16f
        directBtn.typeface = Fonts.regular(this)
        group.addView(phoneticBtn)
        group.addView(directBtn)
        group.check(if (Prefs.defaultBnMode(this) == "direct") directBtn.id else phoneticBtn.id)
        group.setOnCheckedChangeListener { _, checkedId ->
            Prefs.setDefaultBnMode(this, if (checkedId == directBtn.id) "direct" else "phonetic")
        }
        root.addView(group, spaced())

        root.addView(sectionLabel("শব্দ ও কম্পন"))
        val vibrateSwitch = Switch(this)
        vibrateSwitch.text = "চাপে কম্পন (ভাইব্রেশন)"
        vibrateSwitch.textSize = 16f
        vibrateSwitch.typeface = Fonts.regular(this)
        vibrateSwitch.isChecked = Prefs.vibrate(this)
        vibrateSwitch.setOnCheckedChangeListener { _, checked -> Prefs.setVibrate(this, checked) }
        root.addView(vibrateSwitch, spaced())

        val note = TextView(this)
        note.text = "সেটিংস বদলালে কিবোর্ড পরের বার খুললেই নতুন সেটিংসে চলবে। " +
            "কিবোর্ডের ওপরের ⚙ বাটন থেকেও এখানে আসা যায়।"
        note.textSize = 13f
        note.typeface = Fonts.regular(this)
        note.setPadding(0, dp(18), 0, 0)
        root.addView(note)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionLabel(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.typeface = Fonts.medium(this)
        tv.setPadding(0, dp(20), 0, dp(4))
        return tv
    }

    private fun spaced(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(6)
        return lp
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()
}
