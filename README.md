# Meesho Floating Scanner

Floating overlay → camera (ML Kit) → types barcode into the next of 3 fields in Chrome via an Accessibility Service. Never submits.

## Build
1. Install Android Studio (Koala+), JDK 17 (bundled). Open this folder; let Gradle sync (downloads Gradle 8.9 + SDK 35 if prompted).
2. Debug APK: Build > Build APK(s), or `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.
   (If `gradlew` is missing: run `gradle wrapper --gradle-version 8.9` once.)
3. Signed release: Build > Generate Signed App Bundle / APK > APK, create a keystore, choose `release`.
4. Install: `adb install -r app-debug.apk` or copy to phone.

## Setup on the phone (Android 7+)
1. Open the app → tap 1: enable "Display over other apps" for Meesho Scanner.
2. Tap 3: allow Camera and Notifications.
3. Tap 2: Accessibility → Installed apps → Meesho Scanner → On.
   Android 13+ sideloaded APK: if the toggle is greyed out, open App info (button 4) → ⋮ → "Allow restricted settings", then retry.
4. Tap "Start floating scanner". Disable battery optimization for the app if your phone kills background services.

## Use
- Open the Meesho Supplier Panel page in Chrome (the three inputs must be visible on screen).
- Tap the bubble → scan → value goes into Field 1; repeat for Fields 2 and 3. Bubble shows 0/3…3/3.
- ⋮ menu: Rescan last (overwrites the last filled field), Clear last, Reset all, Close overlay.
- Review and press Submit yourself.

## Field mapping
Fields = visible editable inputs in Chrome, ordered top→bottom, then left→right (Chrome's address bar excluded).
If the page has other inputs above your three, set "fields to skip" in the app (e.g. 1 skips one input).

## Notes
- Chrome only exposes web inputs to accessibility while a service is enabled; the first scan after enabling can take a moment.
- Supported browsers: Chrome stable/beta/dev/canary (edit `accessibility_service_config.xml` and `BROWSERS` in ScanAccessibilityService.kt to add more).
