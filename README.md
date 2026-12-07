# Maya AI Clone (Bangla + English) — Android

Voice-first Android assistant inspired by getmaya.online (independent clean-room implementation, not affiliated).

- Voice in Bangla (bn-BD) and English, spoken replies (TTS)
- Open apps, call, WhatsApp, flashlight, web search by voice
- Accessibility control: read screen, click, type, scroll, back/home
- Camera vision + chat via Gemini (your own free API key, stored only on the phone)
- Maya Memory: interactive network graph; AI auto-saves facts

## Install
Repo → Releases → `latest` → download **Maya.apk** → install (allow unknown sources).
Then: Settings tab → paste Gemini key (aistudio.google.com/apikey) → enable Accessibility → Maya Control.

## Build
`gradle assembleDebug` (Android SDK 34, JDK 17).
