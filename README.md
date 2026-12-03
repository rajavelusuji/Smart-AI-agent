# Smart AI Agent — Animated Assistant Edition

Android starter project with a 3D-style female assistant illustration, animated listening/thinking/speaking states,
Tamil-first Android TextToSpeech, voice input, text chat, OpenAI/Gemini provider switching, and safe Android shortcuts.

## What is included
- Kotlin + Jetpack Compose Android app
- Animated avatar presentation (breathing/pulse and status changes)
- Tamil-first speech output using Android TextToSpeech
- Speech input using Android's speech-recognition activity
- OpenAI Responses API backend route
- Gemini text-generation backend route
- Open Dialer and Open WhatsApp shortcuts
- Generated assistant avatar artwork

## Requirements
- Android Studio (recent stable), JDK 17, Android SDK 35
- Node.js 20+
- Android device/emulator, internet connection
- A trusted adult should manage API accounts, keys, and any billing.

## Run backend
```bash
cd server
cp .env.example .env
# Put API keys in .env on the server only; never inside the APK.
npm install
npm start
```
Server default: `http://localhost:3000`

## Run Android
Open `android/` in Android Studio.
For emulator testing the app is configured for `http://10.0.2.2:3000/`.
For a physical phone, change `API_BASE_URL` in `android/app/build.gradle.kts` to your computer's LAN address
for local testing, or preferably a deployed HTTPS backend URL.

Then sync Gradle and choose Run. To create an APK: Build > Build APK(s).

## Tamil voice quality
The app requests Android's Tamil (India) voice (`ta-IN`). Actual voice quality depends on the installed
speech engine and Tamil voice data on the device. Install/enable a Tamil voice in Android text-to-speech
settings if the device does not have one. This is not a cloned human voice.

## Important limitations
- The avatar art is a static illustration with Compose breathing/pulse animation; it is not full 3D skeletal animation
  and its mouth is not lip-synced to speech. A production lip-sync character needs a Rive/Live2D/3D asset and
  viseme or audio-driven animation integration.
- Speech recognition opens only after the user taps the microphone. No background listening.
- Calling uses the dialer, not silent direct calling. User confirms the call.
- WhatsApp is opened only when the user taps its button. No silent messaging.
- This ZIP is source code, not a compiled, signed, or tested APK.

## Production checklist
Add user authentication, HTTPS, per-user authorization, rate limits, quota controls, secure secret management,
privacy notice/consent, delete-history controls, and device testing before release.
