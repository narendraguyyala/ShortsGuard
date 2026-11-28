# ShortsGuard for Android

A local-only Android prototype for limiting the official YouTube Android app's Shorts feed: five detected Shorts items trigger a strict 30-minute break.

## Current behavior

- Targets `com.google.android.youtube` only.
- Uses an Android Accessibility Service to inspect visible accessibility labels locally.
- Counts a new item when the detected Shorts screen's visible content signature changes.
- After five detections, displays a full-screen accessibility overlay while a Shorts screen is foregrounded.
- The 30-minute lockout persists across service/process restarts. Leaving YouTube removes the overlay; returning to Shorts during the lockout shows it again.
- No in-app bypass, account, analytics, or network calls.

## Build an APK

Open this folder in Android Studio (Hedgehog or newer), allow Gradle sync, then choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**.

Requirements: JDK 17+, Android SDK Platform 35, Android Gradle Plugin 8.7.3. The APK output is `app/build/outputs/apk/debug/app-debug.apk`.

A GitHub Actions workflow is included at `.github/workflows/build-apk.yml`. Push this project to a GitHub repository and run **Build ShortsGuard APK** from the Actions tab to build and download the APK artifact.

## Install and enable

1. Install the debug APK on the Android phone.
2. Open ShortsGuard and tap **Enable ShortsGuard**.
3. In Android Accessibility settings, open ShortsGuard under installed/downloaded apps and enable it.
4. Return to ShortsGuard. The home screen should show **Protection is active**.

## Important limitations

- YouTube does not expose private Shorts watch events to third-party apps. Detection is heuristic and depends on the visible accessibility labels and text in the Shorts player.
- The counter treats a change in the visible Shorts content signature as a new Short. It may miss videos or count incorrectly depending on YouTube UI version, language, A/B tests, or accessibility-tree changes. Test it on the target YouTube build before relying on it.
- The overlay is scoped to Shorts screens in the YouTube app, not other apps or regular YouTube screens. Navigation away from Shorts is still possible.
- Strict mode means there is no bypass inside ShortsGuard. A user with control of the phone can still disable the accessibility service, force-stop the app, or uninstall it; a normal third-party app cannot make this tamper-proof.
- Android displays its standard Accessibility permission disclosure. The service reads visible UI text locally and does not transmit it.
