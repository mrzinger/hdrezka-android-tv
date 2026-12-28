# Rezka TV

Unofficial Russian-language Android TV client for Android 8.0 and newer. It needs an up-to-date Android System WebView. The app starts at `https://rezka.ag/`. Use **Адрес** to set a trusted HTTPS site that uses the same catalog markup. Only the host is saved. Cross-host top-level redirects are blocked.

## Using the remote

- Use the arrows and OK to browse **Главная**, **Фильмы**, **Сериалы** or **Поиск**. **Далее** appears when the site supplies a recognized next-page link.
- Open a title with OK. Use Left and Right to select **Смотреть**, **Озвучка**, **Сезон**, **Серия** or **Страница**. The app only shows selection menus when it finds matching options on the site.
- During playback, OK toggles playback and Left or Right seeks ten seconds. Up, Down or Back returns to the controls. Back from the controls closes the title. If the site enters fullscreen, Back exits fullscreen first.
- Some embedded players restrict direct controls and timing. Choose **Страница** to use the original site with a pointer. Move with the arrows, press OK to click, and hold Up or Down at the screen edge to scroll.

The client skips catalog cards marked premium and hides recognized paid controls on the title page. It has no subscription or payment flow. The filters depend on the site's HTML. Unmarked paid options or content inside a separate embedded player may still appear. The site enforces access. Availability, playback and region restrictions depend on the configured site.

## Diagnosing a failed page load

Select **Диагностика** below the catalog toolbar or press **Menu** in the catalog or player. Up and Down scroll the newest-first log. Left and Right select a button. Press Back to close the panel.

The panel shows the app, Android and WebView versions and the last 60 events with elapsed times. It tracks main-page navigation, blocked redirects, HTTP errors, certificate failures, WebView errors, site verification and catalog counts. A finished page load can still be an error page. The log stays in memory and excludes URL paths, search terms and cookies. **Очистить** clears it.

Choose **Проверить DNS** to ask Android to resolve the configured host. The result shows the number of addresses found. A successful lookup does not guarantee that WebView can reach the site. If you see **Anubis**, the app displays the site's own verification or denial page. Press Back to return to the catalog controls.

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

On an Android TV device, check focus visibility across rows, search with the TV keyboard, open a free title, select an episode, play in fullscreen and return with Back. Test a failed address and recovery through **Адрес**. If the site layout changes, update the selectors in `app/src/main/assets/`.

## Installing and updating a release

Download **RezkaTV.apk** from the [latest GitHub release](https://github.com/mrzinger/hdrezka-android-tv/releases/latest) and install it on the TV. If a debug build is installed, uninstall it first. This clears its settings. Keep the signed build installed for future updates.

Release builds check GitHub on startup. Choose **Проверить обновления** for a manual check and **Обновить** to download. If Android opens settings, allow Rezka TV to install unknown apps and press Back. Confirm the Android installer prompt. TV firmware or device policy can block sideloading. Debug builds only check manually and cannot install release updates.

The updater reads update.json from the latest public release. It downloads the APK from that version's tag, independently of the configured catalog address. It checks size, SHA-256, package ID, version name, increasing version code and the installed signing certificate before opening Android's installer. A missing release or network error is quiet on startup.

## Publishing

After merging, tag the tested commit with v followed by the exact versionName from app/build.gradle. The first signed release uses the following commands on an up-to-date main branch.

```sh
git tag v1.2.0
git push origin v1.2.0
```

For each subsequent release increase both versionCode and versionName (three numeric components). Use a new tag each time. The Signed release workflow tests and builds the app, verifies the tag, signs and verifies the APK, then publishes RezkaTV.apk and update.json together. Pull requests test packaging with a temporary key and skip publishing.

The repository secret REZKATV_SIGNING_KEY holds the base64-encoded DER PKCS#8 private key matching .github/release.pem. Keep an encrypted backup outside the repository. Never commit the private key. Restrict write and tag access to trusted maintainers. To restore the secret from a backup, run the following command from a trusted checkout.

```sh
base64 < /path/to/release.pk8 | gh secret set REZKATV_SIGNING_KEY
```
