# AmberOS · Personal AI (v4) — Android APK Project

This repo wraps **AmberOS · Personal AI (v4)** (`app/src/main/assets/index.html`) inside a pure OLED `#000000` edge-to-edge Android WebView app with mic permission support, native `tel:` / `sms:` / `mailto:` / external app deep-links, file/camera picker support, and local LAN cleartext support for Home Assistant / WLED smart-home devices.

## Build & Install Your APK in 4 Steps (Zero Android Studio Needed)
1. **Create a new GitHub repository** (e.g. `amberos-android`) and upload all files from this ZIP (make sure `.github/workflows/build-apk.yml` is included).
2. **Open the `Actions` tab** on GitHub. If prompted, enable workflows and click **Build AmberOS Debug APK → Run workflow**.
3. **Download the APK**: Once the run finishes (~2–3 minutes), click the workflow run and download the **`AmberOS-Personal-AI-v4-APK`** artifact (`app-debug.apk`).
4. **Install on your Samsung Galaxy**: Tap the downloaded `app-debug.apk`, allow *Install unknown apps* if prompted, and launch **AmberOS**.

## Optional: Updating the Web App Later
Replace `app/src/main/assets/index.html` with any newer standalone `AmberOS` HTML file, push to `main`, and GitHub Actions automatically builds a fresh APK.
