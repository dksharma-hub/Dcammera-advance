# D.Cammera – Android Camera Project

**Tagline:** Capture Beyond Limits.  
**Application ID:** `com.dcamera.professional`  
**Version:** 1.1.0  
**Author shown in app:** Dk.shrma  
**Contact shown in app:** 7903544745

This is a native Android Kotlin + Jetpack Compose project. It is not a web app or camera mockup.

## Implemented in this source package

- CameraX live preview using the device camera
- Photo capture saved to `Pictures/D.Cammera`
- Video recording saved to `Movies/D.Cammera` (microphone permission required for audio)
- Front/rear camera switching
- Flash toggle
- Live digital zoom slider and quick zoom stops up to **30x maximum**, limited to the active camera's reported maximum zoom ratio
- Tap-to-select grid overlay
- Exposure compensation slider when supported by the active camera
- Camera hardware report using Camera2 characteristics (camera facing, hardware level, ISO/exposure ranges and RAW capability advertisement)
- Gallery picker handoff to the phone's media picker/gallery
- Settings/about screens
- Author portrait bundled in `app/src/main/res/drawable-nodpi/author_dk_sharma.jpg`
- Author details and dialer shortcut in the About screen

## Important zoom clarification

The 30x setting is **digital zoom**, not a guarantee of 30x optical zoom. The app caps the available zoom at the active camera's reported maximum and at 30x. If a phone supports only 8x, the UI will offer no more than 8x. Heavy digital zoom can reduce image quality.

## Not yet implemented / not to be advertised as complete

This package is an advanced foundation, not a finished commercial DSLR replacement. Full manual ISO/shutter/focus-distance/white-balance capture-request controls, RAW/DNG file capture, computational Night/Portrait/HDR/Panorama modes, selectable high-frame-rate slow motion, time-lapse, in-app indexed gallery, and a full non-destructive photo editor still need implementation and physical-device testing. The Pro screen explicitly reports these limitations rather than pretending they work.

## Build

1. Install a current Android Studio version.
2. Extract the ZIP.
3. Open the `DCammera` folder in Android Studio.
4. Allow Gradle sync and install the Android SDK requested by the project (compile SDK 35).
5. Connect an Android phone with USB debugging enabled, or use an emulator with camera support.
6. Select **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
7. For a command-line build on a machine with Android SDK and Gradle available, run `gradle :app:assembleDebug` (or use the included wrapper if you add the standard Gradle wrapper JAR).

## Compatibility and testing

- Minimum SDK is 26 (Android 8.0).
- Camera capabilities vary by phone and manufacturer.
- This source archive has not been compiled or tested on a physical Android device in this environment. Build and test it in Android Studio before distributing an APK.
- Video audio requires microphone permission. The app requests camera and microphone permissions through its permission flow.

## Privacy

Captured media is saved locally through Android MediaStore. No account, cloud upload, or external API is used by the core capture flow.

## Build APK with GitHub Actions (no Replit required)

This repository includes `.github/workflows/android.yml`.

1. Create a GitHub repository and upload/push the contents of this project.
2. Open the repository's **Actions** tab.
3. Select **Build D.Cammera APK**.
4. Choose **Run workflow** (or push to `main`/`master`).
5. When the workflow succeeds, open the run and download the `D-Cammera-debug-apk` artifact.

The workflow installs JDK 17 and Gradle 8.9 on GitHub's runner and runs `gradle :app:assembleDebug`.
