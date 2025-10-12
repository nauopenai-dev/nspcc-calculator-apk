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

## CI Firebase (optional)
If you want the CI build to use a real Firebase config:

1. Base64-encode your `google-services.json` (e.g. `base64 -w0 google-services.json`).
2. Add the value as the repository secret `FIREBASE_JSON_BASE64`.
3. The workflow will decode it into `app/src/debug/google-services.json` before building.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).
