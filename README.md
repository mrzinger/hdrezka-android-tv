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
