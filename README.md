# PhoneCare Android starter

PhoneCare is a native Android app starter built with Kotlin and Jetpack Compose.

## Project identity
- Application ID: `com.phonecare.utility`
- Minimum Android: API 26 (Android 8.0)
- Compile / target SDK: API 36
- Language: English
- Theme: blue and white

## Current starter functionality
- Dashboard with live battery snapshot and storage overview
- Battery screen with percentage, charging status, temperature when reported, and technology
- Storage overview using `StatFs`
- Basic device information
- Bottom navigation

Large-file scanning, duplicate detection, persistent battery history, charging-session analytics, and AdMob are intentionally not implemented yet.

## Cloud build using GitHub Actions
1. Create a new empty GitHub repository named `PhoneCare-Android`.
2. Upload the contents of this folder to the repository root (not the containing folder itself).
3. Ensure the default branch is named `main`.
4. Open the repository's **Actions** tab and enable Actions if prompted.
5. The workflow runs on pushes to `main`; it can also be started manually with **Run workflow**.
6. Open a successful workflow run and download the `PhoneCare-debug-apk` artifact.
7. Extract the ZIP artifact and install `app-debug.apk` on your Android phone.

The first build downloads Gradle and Android dependencies, so it may take several minutes.

## Important
- This is a debug build for development testing, not a store-ready signed release.
- Do not publish this debug APK to Google Play or other stores.
- Release signing, privacy disclosures, store assets, and store-specific checks will be configured before publication.
- The app currently requests no broad storage permissions and has no backend or advertising SDK.
