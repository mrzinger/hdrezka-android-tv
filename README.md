# Rezka TV

Rezka TV is an unofficial Android TV client with a Russian interface. Browse movies and series by poster, search by title and control playback with the arrows, OK and Back on your TV remote. The app builds a native catalog from the configured site and plays video through Android System WebView.

**[Download RezkaTV.apk](https://github.com/mrzinger/hdrezka-android-tv/releases/latest/download/RezkaTV.apk)** · [Installation and updates](#installing-and-updating-a-release) · [Remote controls](#using-the-remote)

Requires Android 8.0 or newer and an up-to-date Android System WebView. The default site is `https://rezka.ag/`. Use **Адрес** to set a trusted HTTPS site with compatible catalog markup. Only the host is saved. The app blocks top-level redirects to other hosts.

## What's new in 1.3.0

| Expand the sidebar | Save a title |
| --- | --- |
| ![The sidebar expands to show menu names, then collapses to make room for a fifth poster](docs/demos/sidebar.gif) | ![Holding OK adds a star to a poster and holding it again removes the star](docs/demos/bookmarks.gif) |
| Press Left from the first poster in a row. Select the double arrow to show or hide labels. Right returns to the same poster. | Hold OK on a poster to add it to **Закладки**. Hold OK again to remove it. |

**Read about a title without leaving the player.** Choose **Инфо** and use Up and Down to scroll through ratings, cast, runtime and the synopsis. Press Back to close the panel.

![Opening Инфо and scrolling through ratings and credits on the title screen](docs/demos/details.gif)

Back from the next catalog page now restores your previous poster. During playback, a progress bar shows how much video has buffered during a wait. The player can [reuse cached video](#playback-and-storage) when you rewind. It also explains regional restrictions and shows a loading message while switching to a free audio track.

Recorded on an Android TV 14 emulator with the debug build. Titles and available playback options depend on the site.

## What you can do

- **Find a title.** Browse movies and series, page through results or type two characters for suggestions. The app caches posters so returning to the catalog uses less data.
- **Save titles for later.** Bookmark a movie or series from the catalog or its title screen, then find it under **Закладки**.
- **Set up playback.** Choose an audio track, season, episode and resolution when available. The player remembers your quality choice across episodes on the same page.
- **Watch with the remote.** Pause, skip ten seconds in either direction and adjust video volume. The timeline shows elapsed time and buffered video.
- **Handle site-specific controls.** Open **Страница** to use a pointer on the original page. If a page fails to load, **Диагностика** shows recent errors and offers a DNS check.

The catalog and **Диагностика** show the version and an eight-character build ID. Changes to `app/src/main` or `app/build.gradle` automatically change the ID on the next build. Debug builds also show `debug`.

## Using the remote

- The menu runs down the left side of the catalog. Press Left from the first poster in any row to open it at the current section, or at **Далее** from the last row. Press Right to return to that poster. The short menu shows icons and names the selected one. Choose the double arrow at the top to show or hide all the names. The app remembers your choice.
- Use the arrows and OK to browse **Главная**, **Фильмы**, **Сериалы** or **Поиск**. **Далее** appears when the site supplies a recognized next-page link. Back returns to the previous page at the poster you left.
- In **Поиск**, pause after typing at least two characters to see up to five title suggestions from the site. Each suggestion shows a thumbnail, original title, year and rating when available. Press Back to hide the keyboard, then Down and OK to open a suggestion. Choose **Все результаты** or use the keyboard’s search key for the full list. Back closes the search dialog.
- Hold OK on a poster to add or remove a bookmark. A star marks saved titles. **Закладки** lists them, newest first. On the title screen, choose **В закладки** to save the title or **В закладках** to remove it.
- Open a title with OK. Use Left and Right to select **Смотреть**, **Инфо**, **Озвучка**, **Сезон**, **Серия**, **Качество**, **В закладки** or **Страница**. The app only shows selection menus when it finds matching options on the site.
- Choose **Инфо** to see all available title details, including ratings and vote counts, release date, countries, directors, genres, quality, translations, age rating, runtime, collections, cast and synopsis. If the player opens a translation without the full table, the app requests the title page from the same site when you open **Инфо**. The listed quality and translations describe the title. Use the playback menus to see what you can select. Details appear over the right side of the title screen. Left and Right still move between controls. When **Инфо** is focused and the details overflow, Up and Down scroll them. Select **Инфо** again or press Back to hide the details.
- The player prefers free 1080p, then the highest available free resolution. Use **Качество** to change it for the current title. Your selection carries over to other episodes on the same page when available.
- During playback, OK toggles playback and Left or Right seeks ten seconds. Pausing opens the same controls as Back, with **Пауза** and the timeline visible. Press Left or Right to browse the menu, or press OK on **Продолжить** to resume. During playback, each seek briefly shows the timeline and a fading **−10 sec** or **+10 sec** label on the corresponding side. Back returns to the controls. The current season and episode appear below the title when the site identifies both. Back from the controls closes the title. If the site enters fullscreen, Back exits fullscreen first.
- A spinner and **Буферизация…** appear while the video waits for more data at startup or during playback. A percentage and bar show how much of the three seconds of video that playback may need has loaded. Short waits often end before 100%. On the timeline, green shows elapsed time and light blue shows how far you can play from the current position before more data is needed.
- Press Up or Down while playing or paused to adjust the video volume in 5% steps. The level appears briefly on screen. The dedicated volume buttons still control system audio.
- Some embedded players restrict direct controls and timing. Choose **Страница** to use the original site with a pointer. Move with the arrows, press OK to click, and hold Up or Down at the screen edge to scroll.

The client skips catalog cards marked premium and hides recognized paid controls on the title page. If the selected translation requires a subscription, the app tries the first free translation. While that switch loads, the title screen shows **Загрузка плеера…**. When only paid choices remain for about five seconds, it says that no subscription-free option is available and playback stays blocked. It has no subscription or payment flow. The filters depend on the site's HTML. Unmarked paid options or content inside a separate embedded player may still appear. The site enforces access. Availability, playback and region restrictions depend on the configured site. If the site says a video is unavailable in your region, the title screen shows that explanation instead of starting playback.

<details>
<summary>Playback controls and quality options</summary>

| Resume playback or change audio | Select video quality |
| --- | --- |
| ![Playback timeline and controls with Озвучка selected](docs/screenshots/player.png) | ![Available resolutions with 1080p selected](docs/screenshots/quality.png) |

</details>

## Playback and storage

The player saves eligible HTTPS video files and media segments as WebView reads them. It keeps up to **1 GiB** in Android's app cache, evicting the least recently used blocks first. Rewinding or reopening a title can reuse those bytes. The light blue timeline shows what the player has buffered for playback. It doesn't show everything saved on disk.

Each quality has its own video data. Switching to 720p halfway through a movie doesn't make the cache download the first half in 720p. The site controls where playback resumes and how far ahead it loads. If playback keeps stalling, try a lower resolution under **Качество**.

Reuse requires matching requests and explicit server permission to cache the response. Entries expire after at most 24 hours. Combining separate downloads requires a matching strong ETag. Changed stream links, requests with cookies or authentication, and unsupported players may require another download. The cache doesn't provide offline playback.

The catalog and title screen share a separate poster cache of up to 24 MiB in memory and 64 MiB on disk. Posters can be reused for up to seven days, subject to server cache directives. Clearing the app cache in Android settings removes both video and poster files.

Bookmarks stay on the TV and are not synced with a site account. They open on the address set in **Адрес**, so they keep working when you switch to a mirror with the same links. Uninstalling the app or clearing its data removes them.

## Diagnosing a failed page load

Select **Диагностика** in the catalog menu or press **Menu** in the catalog or player. Up and Down scroll the newest-first log. Left and Right select a button. Press Back to close the panel.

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

Run `sh tests/playback.sh` with ffmpeg and one test device or emulator connected. It plays a generated clip in the player, then checks the picture, pause, resume and ten-second seek with remote keys. Gradle uninstalls the debug app afterwards, which clears its settings. The **Android TV** workflow runs this test on an Android 13 emulator.

On an Android TV device, check focus visibility across rows, search with the TV keyboard, open a free title, select an episode, play in fullscreen and return with Back. Test a failed address and recovery through **Адрес**. If the site layout changes, update the selectors in `app/src/main/assets/`.

## Installing and updating a release

Download **RezkaTV.apk** from the [latest GitHub release](https://github.com/mrzinger/hdrezka-android-tv/releases/latest) and install it on the TV. If a debug build is installed, uninstall it first. This clears its settings. Keep the signed build installed for future updates.

Release builds check GitHub on startup. Choose **Обновления** in the sidebar for a manual check and **Обновить** to download. If Android opens settings, allow Rezka TV to install unknown apps and press Back. Confirm the Android installer prompt. TV firmware or device policy can block sideloading. Debug builds only check manually and cannot install release updates.

The updater reads update.json from the latest public release. It downloads the APK from that version's tag, independently of the configured catalog address. It checks size, SHA-256, package ID, version name, increasing version code and the installed signing certificate before opening Android's installer. A missing release or network error is quiet on startup.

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
