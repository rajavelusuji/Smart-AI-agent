# Smart AI Agent — Animated Assistant Edition

Android AI assistant built with Kotlin + Jetpack Compose and a Node.js backend supporting both **OpenAI** and **Gemini** with Tamil-first voice input/output.

## Features
- **Animated avatar & custom launcher icons** (`mipmap-*` icons generated from the assistant portrait) with pulsing Ready / Listening / Thinking / Speaking states
- **Tamil-first voice output** (`ta-IN` with automatic fallback to English `en-IN`), **Stop** button, and replay/copy buttons on every assistant reply
- **Voice input** via Android speech recognition with a `தமிழ்` / `EN` language toggle
- **OpenAI & Gemini switching** with sanitized multi-turn conversation history
- **In-app Settings dialog** to change the backend server URL without rebuilding the APK, run a live **Test Connection** (`/health`), and toggle auto-speak replies
- **Quick starter prompts** (`வணக்கம்!`, `Today's plan`, `Tell a joke`, `Tamil quote`) and keyboard **Send** action
- **Safe Android shortcuts** for Dialer and WhatsApp (user always confirms calls and messages)
- **Automated CI/CD** in [android.yml](.github/workflows/android.yml): runs backend unit tests, builds the APK, uploads it as an artifact, and publishes a direct-download **GitHub Release** on `v*` tags (or manual `release_tag` input)

## Requirements
- Android phone (Android 8.0+ / API 26+) or emulator
- Node.js 20+ (for the backend server)
- OpenAI API key and/or Gemini API key stored **only on the server** (never inside the APK or GitHub source)

## Run the backend locally
```bash
cd server
cp .env.example .env
# Add OPENAI_API_KEY and/or GEMINI_API_KEY in server/.env
npm install
npm test
npm start
```
Default address: `http://localhost:3000`  
Health check: `GET /health` → `{"ok":true,"providers":{"openai":...,"gemini":...}}`

## Deploy the backend (HTTPS)
The included backend is ready for cloud HTTPS hosting:
- **Render (recommended, free tier)**: Connect this repo in Render using the root `render.yaml` Blueprint, then set `OPENAI_API_KEY` and/or `GEMINI_API_KEY` in Render's Environment tab.
- **Docker**: Build from `server/Dockerfile`:
  ```bash
  docker build -t smart-ai-agent-server ./server
  docker run -p 3000:3000 -e GEMINI_API_KEY=your_key smart-ai-agent-server
  ```

After deploying, open **Smart AI Agent** on your phone → tap the **Settings** gear icon → paste your HTTPS URL (for example `https://your-service.onrender.com/`) → tap **Test Connection** → **Save**.

## Build or download the APK
- **GitHub Releases (easiest on a phone)**: Download `Smart-AI-Agent-debug.apk` directly from this repository's **Releases** page — no ZIP extraction required.
- **GitHub Actions**: Run **Actions → Build Smart AI Agent APK → Run workflow**. Optionally pass `api_base_url` to bake in a default server URL and `release_tag` (e.g. `v1.3.0`) to publish a release.
- **Android Studio**: Open `android/`, sync Gradle (JDK 17, Gradle 8.9, SDK 35), and run **Build → Build APK(s)**. Emulator default is `http://10.0.2.2:3000/`.

## Notes & limitations
- The avatar uses a static portrait with animated Compose rings/breathing rather than full 3D skeletal lip-sync.
- Tamil TTS voice quality depends on the installed Tamil speech engine/voice data on the device.
- Speech recognition starts only when you tap the microphone. No background listening.
- Calls open the dialer and WhatsApp opens directly; the app never places calls or sends messages silently.
- Before public distribution, add user authentication, per-user quotas, tighter `ALLOWED_ORIGINS`, and a signed release keystore.
