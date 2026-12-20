# Getting SpendPulse onto a phone

## Build it yourself (fastest)
1. Open this folder in Android Studio (Koala or newer) and let Gradle sync.
2. Build > Build Bundle(s) / APK(s) > Build APK(s).
3. The file lands at `app/build/outputs/apk/debug/app-debug.apk`.

From a terminal, once Android Studio has created the Gradle wrapper:
`./gradlew assembleDebug`

## Build it on GitHub (gives you a shareable link)
1. Push this project to a GitHub repository.
2. `.github/workflows/build-apk.yml` runs on every push to `main`.
3. When it finishes, the Releases page carries `app-debug.apk`.
4. Right-click that file, copy the link, and paste it into the QR page.

The link looks like:
`https://github.com/<you>/<repo>/releases/download/build-7/app-debug.apk`

## Installing on the phone
Android blocks apps from outside the Play Store until you allow it:
Settings > Apps > Special app access > Install unknown apps > pick your browser > Allow.
Then open the link (or scan the QR) and tap the downloaded file.

## Which file is published
The GitHub build runs `assembleRelease` (R8 shrinking on) and publishes it under the old name
`app-debug.apk`, so links that were already shared keep working. It is still signed with the
debug key. Locally, `./gradlew assembleDebug` gives the unshrunk build.

## Debug vs release
`app-debug.apk` is signed with Android's shared debug key. It installs fine for testing but
cannot go on the Play Store, and a phone will not upgrade between a debug and a release build.
For anything beyond testing, create your own keystore and build `assembleRelease`.
