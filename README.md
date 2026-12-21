# JARVIS Android
Real Kotlin + Jetpack Compose app. Voice (SpeechRecognizer), TTS, animated core, MIC ON/OFF loop, Talk Once, task timer/progress/ETA, emergency stop, memory (say "remember that..."), modes, Gemini (paste your own key in AI tab, stored on phone only), phone commands: open any installed app, torch, battery, volume, Wi-Fi/Bluetooth/DND/display panels, alarm, timer, web/YouTube search, home/back/tap/read-screen via optional Accessibility Service.

## Get APK without laptop (recommended)
1. Create free GitHub repo, upload ALL files in this zip (keep folders).
2. GitHub > Actions > Build JARVIS APK > Run workflow.
3. Download artifact JARVIS-APK > install app-debug.apk (allow install unknown apps).
## Or Android Studio
Open folder > Run / Build APK.
## Honest Android limits
Always-on silent wake word, silent Bluetooth/Wi-Fi toggle, tapping inside apps without Accessibility: blocked for normal apps. MIC ON = foreground listening loop for "Jarvis..." commands; Talk Once is most reliable/battery friendly.
