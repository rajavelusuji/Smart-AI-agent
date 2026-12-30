# Download, Build & Install Smart AI Agent APK on Your Android Phone

You do not need a computer or Android Studio to install or rebuild this APK.

## 1. Download the APK directly (easiest)
1. Open this repository on GitHub in Chrome.
2. Tap **Releases** and open the latest release (for example **Smart AI Agent v1.3.0**).
3. Tap `Smart-AI-Agent-debug.apk` to download it directly (no unzip needed).

> Alternatively, open **Actions → Build Smart AI Agent APK**, open the latest green run, and download the `Smart-AI-Agent-APK` artifact ZIP, then extract `app-debug.apk`.

## 2. Install on Android
1. Open your phone's **Files** app and tap the downloaded `.apk`.
2. If prompted, allow your browser or Files app to **Install unknown apps**.
3. Tap **Install**, then open **Smart AI Agent**.
4. You can turn off the **Install unknown apps** permission afterward.

## 3. Connect your AI backend (no APK rebuild needed)
The app works immediately after install, and you can connect any deployed backend straight from the app:
1. Deploy the `server/` folder to an HTTPS host (for example, Render using the included `render.yaml` Blueprint).
2. Add `OPENAI_API_KEY` and/or `GEMINI_API_KEY` as **server environment variables** — never put keys inside the APK or GitHub files.
3. Visit `https://YOUR_BACKEND_HOST/health` in your browser and confirm it returns `{"ok":true,"providers":{...}}`.
4. Open **Smart AI Agent** → tap the **Settings (gear)** icon → paste `https://YOUR_BACKEND_HOST/` → tap **Test Connection** → **Save**.

## 4. Rebuild a custom APK anytime
1. Open **Actions → Build Smart AI Agent APK → Run workflow**.
2. Optionally fill in:
   - `api_base_url`: your HTTPS server URL ending in `/`
   - `release_tag`: a version tag such as `v1.3.1` to publish a GitHub Release automatically
3. Wait about 1 minute for both **Test backend server** and **Build Android APK** to turn green.
