# Build Smart AI Agent APK using only your Android phone

This project uses GitHub Actions to compile the APK in the cloud. You do not need Android Studio on your phone.

## A. Upload the project to GitHub
1. Open https://github.com in Chrome and sign in. Use a private repository named `Smart-AI-Agent`.
2. Extract this ZIP with your phone's Files app.
3. Upload the project contents (not the ZIP itself) to the repository's `main` branch. Ensure `.github/workflows/build-apk.yml` is included. If folder upload is unavailable in mobile view, use Chrome's Desktop site mode.

## B. Build the APK
1. Open the repository and tap **Actions**. Enable workflows if GitHub asks.
2. Select **Build Smart AI Agent APK** → **Run workflow** → **Run workflow**.
3. Wait for the run to finish successfully. Open the run and scroll to **Artifacts**.
4. Download `Smart-AI-Agent-debug-APK`, extract that downloaded ZIP, and locate `app-debug.apk`.

## C. Install on Android
1. Tap `app-debug.apk` in Files.
2. If prompted, allow Files (or your browser) to install unknown apps for this install.
3. Return to the APK, tap **Install**, then open Smart AI Agent.
4. Turn off the install-unknown-apps permission again if you enabled it.

## AI connection requirements
The app shell can build without a backend URL, but AI chat will not work until the included `server/` is deployed to an HTTPS Node.js host. Re-run the workflow and enter the full backend URL ending in `/` in `api_base_url` (for example `https://your-service.example/`). Do not put API keys in this field.

Set `OPENAI_API_KEY` and/or `GEMINI_API_KEY` as server environment secrets. Never put keys in the Android source, APK, GitHub files, chat, or screenshots. A trusted adult should manage API accounts, keys, and any billing.

The server has `/health` and `/chat` routes. Visiting `https://YOUR_BACKEND_HOST/health` should return `{"ok":true}`.

The avatar is an illustration with simple animation, not full 3D lip-sync. The included README documents other limitations.

## If the build fails
Open the failed run → **Build debug APK** step → copy the first error message (never share API keys) and use it to troubleshoot.
