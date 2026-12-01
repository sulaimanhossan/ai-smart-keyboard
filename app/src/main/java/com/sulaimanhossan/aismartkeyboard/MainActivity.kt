package com.sulaimanhossan.aismartkeyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Welcome / onboarding screen: enable the keyboard, pick it, grant the mic. */
class MainActivity : Activity() {

    private var statusView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(24), dp(28), dp(24), dp(24))

        val title = TextView(this)
        title.text = "AI Smart Keyboard"
        title.textSize = 26f
        title.typeface = Fonts.medium(this)
        root.addView(title)

        val subtitle = TextView(this)
        subtitle.text = "স্মার্ট বাংলা ও ইংরেজি কিবোর্ড — ফোনেটিক বাংলা, সরাসরি বাংলা অক্ষর, ভয়েস টাইপিং আর AI সাজেশন।"
        subtitle.textSize = 15f
        subtitle.typeface = Fonts.regular(this)
        subtitle.setPadding(0, dp(8), 0, 0)
        root.addView(subtitle)

        val steps = TextView(this)
        steps.text = "চালু করার ধাপ:\n" +
            "১. নিচের প্রথম বাটনে চেপে তালিকা থেকে AI Smart Keyboard চালু করো।\n" +
            "২. দ্বিতীয় বাটনে চেপে বর্তমান কিবোর্ড হিসেবে AI Smart Keyboard বেছে নাও।\n" +
            "৩. ভয়েস টাইপিং চাইলে মাইকের অনুমতি দাও।"
        steps.textSize = 15f
        steps.typeface = Fonts.regular(this)
        steps.setPadding(0, dp(16), 0, 0)
        root.addView(steps)

        val status = TextView(this)
        status.textSize = 14f
        status.typeface = Fonts.regular(this)
        status.setPadding(0, dp(16), dp(4), dp(8))
        statusView = status
        root.addView(status)

        val enableBtn = Button(this)
        enableBtn.text = "১. কিবোর্ড চালু করো"
        enableBtn.typeface = Fonts.medium(this)
        enableBtn.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        root.addView(enableBtn, spaced())

        val pickBtn = Button(this)
        pickBtn.text = "২. কিবোর্ড বেছে নাও"
        pickBtn.typeface = Fonts.medium(this)
        pickBtn.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        root.addView(pickBtn, spaced())

        val micBtn = Button(this)
        micBtn.text = "মাইকের অনুমতি দাও (ভয়েস টাইপিং)"
        micBtn.typeface = Fonts.medium(this)
        micBtn.setOnClickListener {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "মাইকের অনুমতি ইতিমধ্যে দেওয়া আছে", Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            }
        }
        root.addView(micBtn, spaced())

        val settingsBtn = Button(this)
        settingsBtn.text = "সেটিংস"
        settingsBtn.typeface = Fonts.medium(this)
        settingsBtn.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        root.addView(settingsBtn, spaced())

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            Toast.makeText(
                this,
                if (granted) "মাইকের অনুমতি পাওয়া গেছে" else "মাইকের অনুমতি মেলেনি — ভয়েস টাইপিং চলবে না",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun updateStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        val defaultId = Settings.Secure.getString(
            contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: ""
        val isDefault = defaultId.contains(packageName)
        statusView?.text = "অবস্থা: কিবোর্ড " +
            (if (enabled) "চালু আছে" else "চালু নেই") + " · বর্তমান কিবোর্ড হিসেবে " +
            (if (isDefault) "বেছে নেওয়া হয়েছে" else "বেছে নেওয়া হয়নি")
    }

    private fun spaced(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(10)
        return lp
    }

    private fun dp(v: Int): Int = (resources.displayMetrics.density * v).toInt()
}
