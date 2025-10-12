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

### CI Firebase (optional)
If your build needs Firebase services, create a repository secret `FIREBASE_JSON_BASE64` that contains the Base64-encoded contents of your `google-services.json`. The workflow will restore it into `app/src/debug/google-services.json`. When the secret is not defined, the CI run skips Firebase setup and still succeeds.

## Replace HTML
Put your file at `app/src/main/assets/index.html` (already added).
