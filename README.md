# Glassfold

A private photo gallery for Android that shows your albums as frosted-glass folders.
Tap a folder to fan its photos out, tap again to open it, tap a photo to view it full screen.

- Reads the photos and videos already on your phone. It has no internet permission, so nothing leaves the phone.
- **+** on the Camera folder (or in any album) copies photos you pick into that album. The originals stay where they are.
- **Lock** hides an album behind a 4-digit PIN or your fingerprint/face. It hides the album inside Glassfold only; other gallery apps still show those files.
- Long-press a folder for Open, Add photos and Lock/Unlock.
- Android 10 or newer.

## Build

The GitHub Actions workflow in `.github/workflows/build.yml` builds `Glassfold.apk` on every push to `main`
and puts it on the `apk` branch. It fails the build if the APK ever asks for the internet permission.

To build it yourself: open this folder in Android Studio and choose **Build > Build APK(s)**, or run

```
./gradlew assembleRelease
```

The APK is signed with a local key in `app/glassfold.jks` so updates install over each other.
It is a personal key for side-loading, not for a store.

Fonts: Onest and JetBrains Mono, SIL Open Font License (see `licenses/`).
