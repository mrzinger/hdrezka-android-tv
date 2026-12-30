# Developing Rezka TV

[Back to Rezka TV](../README.md)

Run commands from the repository root.

## Local development on Apple Silicon

Run these commands from the project root. Setup downloads Temurin 17, Gradle 8.9, the Android SDK and an Android TV 14 ARM64 image. Review the SDK license when prompted.

```sh
./dev setup
./dev emulator
```

Leave the emulator running. Once Android TV has booted, open a second terminal in the project root.

```sh
./dev run     # Build, install and launch the debug APK
./dev logs    # Follow the running app's logcat output until Ctrl+C
```

Use `./dev build` for the APK alone and `./dev test` for the JavaScript fixtures, debug unit tests and lint. The fixtures need Node.js. Use `./dev adb shell input keyevent KEYCODE_DPAD_RIGHT` to simulate a remote button. Close the emulator with `./dev stop`.

The script sets environment variables only for its child processes. Tools, downloads, the virtual device, Android settings and Gradle's user cache live in `~/Dev/android-env`. Project build outputs and the project cache stay in the checkout. The script uses ADB server port 5041 and checks for `RezkaTV_API_34` on `emulator-5580` before deploying. It leaves physical devices alone.

## Build and install

Use JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 34.0.0. Set `ANDROID_HOME` to the SDK path or set `sdk.dir` in local.properties. From the project root run

```sh
gradle :app:assembleDebug :app:lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The Android TV workflow in GitHub Actions also builds a **RezkaTV-debug** artifact on push, pull request or manual dispatch. The repository uses an installed Gradle distribution.

## Verification

Run `sh tests/run.sh` with Node.js available. The fixture tests exercise catalog parsing and player setup without contacting the site.

Run `sh tests/playback.sh` with ffmpeg and one test device or emulator connected. It plays generated clips in the site's player and the app's own, then checks the picture, pause, resume, ten-second seek, episode change and fallback with remote keys. It also ends the app during a series, starts it again and checks that audio, season, episode and position return in both players. The script uninstalls the debug app, which clears its settings. The **Android TV** workflow runs this test on an Android 13 emulator.

On an Android TV device, check focus visibility across rows, search with the TV keyboard, open a free title, select an episode, play in fullscreen and return with Back. Test a failed address and recovery through **Адрес**. If the site layout changes, update the selectors in `app/src/main/assets/`.

## Publishing

After merging, tag the tested commit with v followed by the exact versionName from app/build.gradle. For example, the first signed release used these commands on an up-to-date main branch.

```sh
git tag v1.2.0
git push origin v1.2.0
```

For each subsequent release increase both versionCode and versionName (three numeric components). Use a new tag each time. The Signed release workflow tests and builds the app, verifies the tag, signs and verifies the APK, then publishes RezkaTV.apk and update.json together. Pull requests test packaging with a temporary key and skip publishing.

The repository secret REZKATV_SIGNING_KEY holds the base64-encoded DER PKCS#8 private key matching .github/release.pem. Keep an encrypted backup outside the repository. Never commit the private key. Restrict write and tag access to trusted maintainers. To restore the secret from a backup, run the following command from a trusted checkout.

```sh
base64 < /path/to/release.pk8 | gh secret set REZKATV_SIGNING_KEY
```
