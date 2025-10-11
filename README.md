# NSPCC Calculator APK

This project wraps your HTML calculator into an Android WebView app.

## Build locally (Android Studio)
1. Open this folder in **Android Studio**.
2. Let it sync Gradle. (SDK 35 target; JDK 17)
3. Run ▶ to install *app* on a device/emulator.

## Build on GitHub Actions
1. Push this project to a GitHub repo.
2. The provided workflow `.github/workflows/android.yml` builds a Debug APK.
3. Download the artifact from the Actions run.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).
