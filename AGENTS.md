# Developing Rezka TV

These instructions apply throughout the repository. Rezka TV is a Russian-language Android TV client. It uses Java views for the TV interface and Android System WebView for site content and playback. The app ID is `tv.rezka.client`.

## Start here

1. Read the relevant section of [README.md](README.md) for user-facing behavior. Check for more specific instructions in the directories you will edit.
2. Run `git status --short --branch` and inspect existing changes. If this is a source snapshot without Git metadata, compare the affected files with the intended GitHub branch before publishing. Preserve unrelated work.
3. Pick one observable outcome. Trace the relevant input through the files below. For a bug, reproduce it or write a failing test before changing the code when possible.
4. Make the smallest coherent change. Follow the surrounding code style. Update tests for changed behavior and the README for changes to controls, installation or setup.
5. Run the relevant checks below. Report what changed, what passed, and what remains unverified.

## Where to make changes

Java sources live in `app/src/main/java/tv/rezka/client/`. The scripts in `app/src/main/assets/` ship inside the APK and run in the loaded page.

| Area | Start with | Follow the data |
| --- | --- | --- |
| Catalog, search, pagination | `MainActivity.java`, `catalog.js` | `load` opens the page, `readCatalog` reads the script result, and `Cards` fills the native grid. |
| Title screen and remote | `PlayerActivity.java`, `player.js` | `dispatchKeyEvent` routes keys by mode. `control`, `choose` and `refreshPanel` call `window.rezkaTV`. |
| Own player (experimental) | `VideoPlayer.java`, `player.js` | `openVideo` polls `rezkaTV('source')` for the address the site's player uses, then `VideoPlayer` answers the same playback commands. `useSitePlayer` is the fallback. |
| Bookmarks | `Bookmarks.java` | Both activities load, toggle and save the same list. Entries are keyed by URL path so they follow the configured site. |
| Resuming a title | `Progress.java`, `PlayerActivity.java`, `player.js` | `restoreScript` passes the saved option keys to the page, `restoring` selects them one at a time, and `saveProgress` stores the position of whichever player is active. |
| WebView and networking | `Site.java` | `origin` validates the site. `browser` sets WebView options. `onPageReadable` runs before `onPageFinished`, which waits for every image. `Client` handles navigation and errors for both activities. |
| In-app diagnostics | `Diagnostics.java` | Open **Диагностика** or press Menu. Keep the event history bounded and in memory. `Diagnostics.debug` records details only in the debug mode, which is off by default. |
| Files loaded by a title (debug mode) | `ResourceLoads.java`, `trace.js` | `PlayerActivity.trace` drains finished page requests from `rezkaTrace`, and `VideoPlayer.Trace` reports the own player's. Show types and hosts only. |
| Updates | `AppUpdater.java`, `Release.java` | Follow the update check from `MainActivity` through metadata validation, APK verification and Android installer handoff. |
| App configuration | `app/build.gradle`, `app/src/main/AndroidManifest.xml` | Check SDK levels, dependencies, version, TV launcher, permissions and providers here. |

### Keep Java and JavaScript in sync

- `catalog(document, origin)` returns `{items, count, next, gate?}`. Each item has `title`, `href`, `info` and `image`. `count` is the number of cards before filtering. The optional gate values are `checking`, `denied` and `error`.
- `window.rezkaTV(action, group, index)` handles `status`, `list`, `pick`, `play`, `pause`, `toggle`, `seek`, `source`, `frame`, `progress` and `page`. `frame` returns the current picture as a JPEG data URL. When the browser forbids reading it, the picture stays on top of the page until the next video starts and the result is null. `source` returns `{url, episode}`, `{pending}`, `'blocked'` or null, and only for a free selected option. `episode` has the format of `episodeChoices` in `status`. The first `source` request for a video passes `true` to start a new search. `play` takes an optional start position in seconds. `pick` takes `true` as its last argument when the app's own player is on. After a new audio track, `status` then stays blocked with `restoring` set until the page is back at the same episode. Before installing the script on the first page, the app sets `window.rezkaRestore` to `{keys, position}` for the saved audio, season and episode. `status` is blocked with `restoring` set until they are selected, then moves the site's player to the position before it reports `ready`. Group indices 0, 1 and 2 mean audio, season and episode. For `seek`, the second argument is a signed offset in seconds. It never changes whether the video plays. The site's player can interrupt the film with a separate video, then reload the film from the start and play it. The script keeps the sought position and the viewer's pause through that, and never seeks the interrupting video. Until the film is back, `status`, `playback` and `progress` report its position and duration.
- `window.rezkaTrace()` returns `{loads, videos, frames}`. `loads` holds the requests finished since the last call as `{url, type, time, size, ago}`, where `ago` is the milliseconds since the request started. The addresses must not leave `PlayerActivity`.
- When changing a selector or return value, update the script, its Java consumer and the matching fixture in `tests/` together. Keep the scripts compatible with WebView. Use fixed command names and safely encode values passed to JavaScript.
- Keep WebView calls and view changes on the UI thread. Run blocking network and file work off that thread. Ignore stale callbacks after navigation and cancel polling when the activity pauses or the view is destroyed.

## Build and test

Run commands from the repository root. Check `app/build.gradle` and `.github/workflows/android.yml` for current versions. This project uses installed Gradle, with no wrapper. The build environment uses JDK 17, Gradle 8.9, Android SDK Platform 35 and Build Tools 34.0.0. Set `ANDROID_HOME` or configure `sdk.dir` in local `local.properties`.

| Change | Check |
| --- | --- |
| Catalog or player scripts | `sh tests/run.sh` with Node.js. The fixtures use a simulated DOM and require no live site. |
| Playback | `sh tests/playback.sh` with ffmpeg and one connected test device or emulator. It plays a generated clip in the player and requires no live site. |
| App code or resources | `gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` |
| Updates or release packaging | `gradle :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease`. See `app/src/test/java/tv/rezka/client/ReleaseTest.java`. |
| Playback, player scripts or title screen | The checks above, then the instrumented tests and the affected title on [Android 11 with WebView 159](#required-test-device). |
| Documentation only | Check paths, links and commands against the current tree. |

For a connected test device or emulator, check the target before installing. Use `adb -s SERIAL` if multiple devices are connected.

```sh
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n tv.rezka.client/.MainActivity
adb shell input keyevent KEYCODE_DPAD_RIGHT
adb shell input keyevent KEYCODE_DPAD_CENTER
adb shell input keyevent KEYCODE_BACK
```

An APK signed with a different key cannot replace the installed app. Uninstalling clears settings. Use a separate test device or emulator when signatures differ.

### Required test device

Run device tests on **Android 11 (API 30) with Android System WebView 159.0.8154.107**. A pass on another version doesn't replace this check. The `./dev emulator` image is Android 14 with WebView 113, where the site can load video differently, and CI uses Android 13.

On the maintainer's Mac, `~/Dev/android-env/bin/rezka11` starts the `Rezka_API_30` emulator as `emulator-5582`, checks both versions and opens the installed app. It uses ADB server port 5041. Elsewhere, prepare a device with the same versions. Confirm them before testing. An emulator that has run for hours can start sound, and so playback, several seconds late. Restart it if playback tests time out:

```sh
export ANDROID_ADB_SERVER_PORT=5041   # Only for the maintainer's emulators
adb -s emulator-5582 shell getprop ro.build.version.release
adb -s emulator-5582 shell dumpsys webviewupdate | grep 'Current WebView package'
```

`tests/playback.sh` ends with a Gradle task that uninstalls the app and clears its data. To keep the data, generate the clips with the `ffmpeg` commands from that script, build with `gradle :app:assembleDebug :app:assembleDebugAndroidTest`, then run:

```sh
adb -s emulator-5582 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5582 install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5582 shell am instrument -w tv.rezka.client.test/androidx.test.runner.AndroidJUnitRunner
```

For a problem with one title, also open that title on the live site. Try a first visit and a return visit, and press **Смотреть** both immediately and after the page settles. Check that the button still says **Плеер: свой** and the picture moves. **Плеер: сайта (резервный)** means the app's player failed. Report the Android and WebView versions with the result.

### Verify the behavior you changed

- **TV controls** — Keep labels in Russian. Test with arrows, OK and Back alone. Check initial focus, visible focus, hidden options, dialogs, fullscreen and returning to the catalog. Keep **Страница** available for site controls the native panel cannot operate.
- **Catalog** — Check search, pagination, empty results, premium filtering and recovery after a failed load. Distinguish DNS errors, redirects, HTTP errors, verification pages and selector mismatches. An HTTP 200 response can still contain a denial page.
- **Playback** — Use a playable clip with visible motion and audio. Confirm picture, advancing time, pause, ten-second seek and resume. If audio plays alone, check the active video element, decoded frames, viewport bounds, clipping ancestors and overlays. Verify the rendered picture. An accepted play command alone proves little.
- **Live site** — Record the device, Android and WebView versions and the observed outcome. Report fixture, emulator and live-site results separately. If a network or regional restriction prevents playback, mark that check as blocked.

## Boundaries and delivery

- Keep catalog and title navigation on the configured HTTPS origin. Preserve TLS validation, disabled WebView file/content access and premium filtering. Respect site verification, payment and regional restrictions.
- Keep cookies, credentials, search terms, full URLs and stream addresses out of logs and public test artifacts. Use synthetic data for fixtures.
- Debug builds allow manual update checks. Signed releases also check at startup. Preserve size, SHA-256, package, version and signer checks, and Android's installation confirmation. Never commit signing keys or expose secrets in logs.
- Before pushing, review the exact diff and target branch. Include only intended files. For GitHub Actions, verify the run belongs to the pushed commit. The **Android TV** workflow uploads the **RezkaTV-debug** artifact. It runs on pull requests, `main` and `v*` tags. For a branch without a pull request, start it manually.
- Publish a release only when requested. Follow the [release skill](.claude/skills/release/SKILL.md). If a release contains only minor or medium bug fixes, increment only the patch version. Review `.github/workflows/release.yml` and `.github/package-release.sh` first. A pull request tests packaging with a disposable key. Pushing a matching `v<versionName>` tag triggers signing and publication. Verify both `RezkaTV.apk` and `update.json` before announcing a release.
