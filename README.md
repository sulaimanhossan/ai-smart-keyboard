# AI Smart Keyboard

A premium Bengali & English system keyboard for Android — original design
(deep navy + graphite + soft white, violet accent, cyan highlights),
dark theme by default with a light theme in Settings.

## Features

- **Bengali Phonetic (default)** — Avro-style rule-based transliteration,
  fully on-device: type `ami` → আমি, `bangla` → বাংলা, `sundor` → সুন্দর.
  Adjacent consonants join automatically (`ekTu` → এক্টু), with a live
  composing region that commits on space / punctuation / enter.
- **Bengali Direct** — full character layout: digits ১-০, vowels, four
  consonant rows, and the kar/hasant row (্) for যুক্তাক্ষর.
- **English QWERTY** — one-tap shift, double-tap caps lock, number row.
- **Symbols layout** and a **scrollable emoji panel** (~120 emojis).
- **Toolbar** — AI button (on-device suggestions that *learn the words you
  type* — a private on-device frequency map ranked ahead of the built-in
  Bengali + English word list), voice typing (Android SpeechRecognizer,
  bn_BD), clipboard **history** panel (last 10 copied texts, one-tap paste,
  clear-all), Settings shortcut, and an expand row with a
  theme toggle and a translation button (cloud AI translation is not faked —
  it honestly reports that setup is pending).
- **Onboarding + Settings** — enable/pick the keyboard, grant the mic;
  theme, number row, default Bengali mode and key-press vibration.

No third-party dependencies: Android framework APIs + Kotlin stdlib only.
Permissions: `RECORD_AUDIO` (voice typing) and `VIBRATE` only.

## Build

- **GitHub Actions**: push to `main` (or run the workflow manually) —
  `.github/workflows/build.yml` builds a debug APK and uploads it as the
  `ai-smart-keyboard-apk` artifact. The workflow uses
  `gradle/actions/setup-gradle` (no wrapper is committed).
- **Gradle locally**: `gradle assembleDebug` (JDK 17, Android SDK 34).

## Phonetic engine tests

The transliteration engine is pure Kotlin and JVM-tested:

```bash
kotlinc app/src/main/java/com/sulaimanhossan/aismartkeyboard/PhoneticEngine.kt \
        phonetic-test/TestMain.kt -include-runtime -d phonetic-test/build/test.jar
java -jar phonetic-test/build/test.jar
```

Package: `com.sulaimanhossan.aismartkeyboard` · minSdk 24 · targetSdk 34
