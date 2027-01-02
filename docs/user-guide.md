# Rezka TV user guide

[Back to Rezka TV](../README.md) · [Remote controls](#using-the-remote) · [Storage](#playback-and-storage) · [Troubleshooting](#diagnosing-a-failed-page-load)

## Installing and updating a release

Requires Android 8.0 or newer and an up-to-date Android System WebView.

Download **RezkaTV.apk** from the [latest GitHub release](https://github.com/mrzinger/hdrezka-android-tv/releases/latest) and install it on the TV. If a debug build is installed, uninstall it first. This clears its settings. Keep the signed build installed for future updates.

Release builds check GitHub on startup. Choose **Обновления** in the sidebar for a manual check and **Обновить** to download. If Android opens settings, allow Rezka TV to install unknown apps and press Back. Confirm the Android installer prompt. TV firmware or device policy can block sideloading. Debug builds only check manually and cannot install release updates.

The updater reads update.json from the latest public release. It downloads the APK from that version's tag, independently of the configured catalog address. It checks size, SHA-256, package ID, version name, increasing version code and the installed signing certificate before opening Android's installer. A missing release or network error is quiet on startup.

## Site settings

The default site is `https://rezka.ag/`. Use **Адрес** to set a trusted HTTPS site with compatible catalog markup. Only the host is saved. The app blocks top-level redirects to other hosts. The app uses Android System WebView for the catalog and the default site player. You can also try the [experimental Android player](#experimental-player).

## Using the remote

### Catalog and search

- The menu runs down the left side of the catalog. Press Left from the first poster in any row to open it at the current section, or at **Далее** from the last row. Press Right to return to that poster. The short menu shows icons and names the selected one. Choose the double arrow at the top to show or hide all the names. The app remembers your choice.
- Use the arrows and OK to browse **Главная**, **Фильмы**, **Сериалы** or **Поиск**. **Далее** appears when the site supplies a recognized next-page link. Back returns to the previous page at the poster you left.
- In **Поиск**, pause after typing at least two characters to see up to five title suggestions from the site. Each suggestion shows a thumbnail, original title, year and rating when available. Press Back to hide the keyboard, then Down and OK to open a suggestion. Choose **Все результаты** or use the keyboard’s search key for the full list. Back closes the search dialog.
- Hold OK on a poster to add or remove a bookmark. A star marks saved titles. **Закладки** lists them, newest first. On the title screen, choose **В закладки** to save the title or **В закладках** to remove it.

### Title details and playback

- Open a title with OK. Use Left and Right to select **Смотреть**, **Инфо**, **Озвучка**, **Сезон**, **Серия**, **Качество**, **В закладки**, **Плеер** or **Страница**. The app only shows selection menus when it finds matching options on the site.
- Choose **Инфо** to see all available title details, including ratings and vote counts, release date, countries, directors, genres, quality, translations, age rating, runtime, collections, cast and synopsis. If the player opens a translation without the full table, the app requests the title page from the same site when you open **Инфо**. The listed quality and translations describe the title. Use the playback menus to see what you can select. Details appear over the right side of the title screen. Left and Right still move between controls. When **Инфо** is focused and the details overflow, Up and Down scroll them. Select **Инфо** again or press Back to hide the details.
- The player prefers free 1080p, then the highest available free resolution. Use **Качество** to change it for the current title. Your selection carries over to other episodes on the same page when available.
- The audio, season and episode buttons name the current selection when the site marks it, such as **Озвучка: Дубляж**, **Сезон 2** and **Серия 7**.
- Open a movie or series again to continue where you stopped. The app selects the last audio track, season and episode, shows the saved time and offers **Продолжить**. This also works after the app or the TV restarts. A video that ended or stopped in its last minute starts from the beginning, on the same episode. Browsing other episodes without playing them keeps your place. If the saved track is gone, the app keeps the site's choice.
- During playback, OK toggles playback and Left or Right seeks ten seconds. Pausing opens the same controls as Back, with **Пауза** and the timeline visible. Press Left or Right to browse the menu, or press OK on **Продолжить** to resume. A fading pause or play icon in the center confirms each change. During playback, each seek briefly shows the timeline and a fading **−10 sec** or **+10 sec** label on the corresponding side. Back returns to the controls. The current season and episode appear below the title when the site identifies both. Back from the controls closes the title. If the site enters fullscreen, Back exits fullscreen first.
- A spinner and **Буферизация…** appear while the video waits for more data at startup or during playback. The percentage and bar show progress toward the buffer target. The Android player targets one second at startup and after a seek, then three seconds if it runs out of video during playback. The site player uses a three-second estimate. Short waits often end before 100%. On the timeline, green shows elapsed time and light blue shows how far you can play from the current position before more data is needed.
- Press Up or Down while playing or paused to adjust the video volume in 5% steps. The level appears briefly on screen. The dedicated volume buttons still control system audio.
- If the player is still loading after 15 seconds, you can keep waiting or choose **Страница**. Some embedded players restrict direct controls and timing. Choose **Страница** to use the original site with a pointer. Move with the arrows, press OK to click, and hold Up or Down at the screen edge to scroll.

### Experimental player

The title screen has a **Плеер** button. **Плеер: сайта** is the default and plays video inside the site's page. **Плеер: свой** plays the same stream in the app's own player. The choice is remembered, and switching keeps your position. **Озвучка**, **Сезон**, **Серия** and **Качество** still come from the site and reopen the video after a change. If the app's player can't open a video, the site's player takes over at the same position, a message says so and the button shows **Плеер: сайта (резервный)**. Changing the episode, audio or quality tries the app's player again. If the video server doesn't answer, the app's player keeps reconnecting for about a minute and a half before the site's player takes over. **Диагностика** shows the reason. Opening it with **Menu** during playback also records the active player, the picture's resolution, the seconds buffered ahead and dropped frames.

The app's player doesn't show the site's separate subtitles and doesn't save video to disk yet.

### Availability

The client skips catalog cards marked premium and hides recognized paid controls on the title page. If the selected translation requires a subscription, the app tries the first free translation. While that switch loads, the title screen shows **Загрузка плеера…**. It does the same when choosing another audio track opens a new page on the site. When only paid choices remain for about five seconds, it says that no subscription-free option is available and playback stays blocked. It has no subscription or payment flow. The filters depend on the site's HTML. Unmarked paid options or content inside a separate embedded player may still appear. The site enforces access. Availability, playback and region restrictions depend on the configured site. If the site says a video is unavailable in your region, the title screen shows that explanation instead of starting playback.

## Playback and storage

The site player saves eligible HTTPS video files and media segments as WebView reads them. It keeps up to **1 GiB** in Android's app cache, evicting the least recently used blocks first. Rewinding or reopening a title can reuse those bytes. The light blue timeline shows what the player has buffered for playback. It doesn't show everything saved on disk.

Changing **Озвучка** or **Качество** keeps your place in the same episode or film. If the site resets the episode after an audio change, the app reselects it when available. Different cuts can show different scenes at the same timestamp.

When possible, the player keeps the last frame on screen until playback resumes. If the track opens a new page and the browser blocks copying video from another server, the poster can appear instead. Choosing a different episode brings back the poster.

Each quality has its own video data. Switching to 720p halfway through a movie doesn't make the cache download the first half in 720p. If playback keeps stalling, try a lower resolution under **Качество**.

Reuse requires matching requests and explicit server permission to cache the response. Entries expire after at most 24 hours. Combining separate downloads requires a matching strong ETag. Changed stream links, requests with cookies or authentication, and unsupported players may require another download. The cache doesn't provide offline playback.

The catalog and title screen share a separate poster cache of up to 24 MiB in memory and 64 MiB on disk. Posters can be reused for up to seven days, subject to server cache directives. Clearing the app cache in Android settings removes both video and poster files.

The app saves your place about every five seconds during playback, and when you pause or leave. It remembers the last 500 titles, on this TV only. Clearing the app's data removes them.

Bookmarks stay on the TV and are not synced with a site account. They open on the address set in **Адрес**, so they keep working when you switch to a mirror with the same links. Uninstalling the app or clearing its data removes them.

## Diagnosing a failed page load

Select **Диагностика** in the catalog menu or press **Menu** in the catalog or player. Up and Down scroll the newest-first log. Left and Right select a button. Press Back to close the panel.

The panel shows the app, Android and WebView versions and the last 60 events with elapsed times. It tracks main-page navigation, blocked redirects, HTTP errors, certificate failures, WebView errors, site verification and catalog counts. It also shows how long the site took to answer, when the catalog appeared, when the title's player was ready and how long the first frame took after you pressed OK. A finished page load can still be an error page. The log stays in memory and excludes URL paths, search terms and cookies. **Очистить** clears it.

Choose **Проверить DNS** to ask Android to resolve the configured host. The result shows the number of addresses found. A successful lookup does not guarantee that WebView can reach the site. If you see **Anubis**, the app displays the site's own verification or denial page. After verification, the catalog controls return while the requested page loads. Press Back to return to the catalog controls.

### Debug mode

The debug mode is off by default. To turn it on, open **Диагностика** and select **Режим отладки: выключен** with Left or Right, then press OK. The label changes to **Режим отладки: включён**. The app remembers the choice until you turn it off the same way.

While a video loads or buffers, a panel in the top left corner counts loaded, waiting and failed files. Below the counts it lists up to four waiting files, with the app player's own and video files first, and the latest results, with each file's type, host, time, size or error. It disappears when the video plays. The panel can keep listing a page's file as waiting (**→**) after the request was canceled or finished inside an embedded player, because the app can't see those results.

The log in **Диагностика** keeps the last 500 events instead of 60. It adds each file request, remote commands, option changes, the video's state, decoder and formats, dropped frames and the location of script errors. The same events go to Android's log under the `RezkaTV` tag, so you can save them from a computer with `adb logcat -d -s RezkaTV`. The debug mode records file types and hosts, never full addresses.

### Version and build ID

The catalog and **Диагностика** show the version and an eight-character build ID. Changes to `app/src/main` or `app/build.gradle` automatically change the ID on the next build. Debug builds also show `debug`.
