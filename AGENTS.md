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
| WebView and networking | `Site.java` | `origin` validates the site. `browser` sets WebView options. `Client` handles navigation and errors for both activities. |
| In-app diagnostics | `Diagnostics.java` | Open **Диагностика** or press Menu. Keep the event history bounded and in memory. |
| Updates | `AppUpdater.java`, `Release.java` | Follow the update check from `MainActivity` through metadata validation, APK verification and Android installer handoff. |
| App configuration | `app/build.gradle`, `app/src/main/AndroidManifest.xml` | Check SDK levels, dependencies, version, TV launcher, permissions and providers here. |

### Keep Java and JavaScript in sync

- `catalog(document, origin)` returns `{items, count, next, gate?}`. Each item has `title`, `href`, `info` and `image`. `count` is the number of cards before filtering. The optional gate values are `checking`, `denied` and `error`.
- `window.rezkaTV(action, group, index)` handles `status`, `list`, `pick`, `play`, `pause`, `toggle`, `seek`, `source`, `frame`, `progress` and `page`. `frame` returns the current picture as a JPEG data URL. When the browser forbids reading it, the picture stays on top of the page until the next video starts and the result is null. `source` returns `{url}`, `{pending}`, `'blocked'` or null, and only for a free selected option. `play` takes an optional start position in seconds. Before installing the script on the first page, the app sets `window.rezkaRestore` to `{keys, position}` for the saved audio, season and episode. `status` is blocked with `restoring` set until they are selected, then moves the site's player to the position before it reports `ready`. Group indices 0, 1 and 2 mean audio, season and episode. For `seek`, the second argument is a signed offset in seconds.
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

### Verify the behavior you changed

- **TV controls** — Keep labels in Russian. Test with arrows, OK and Back alone. Check initial focus, visible focus, hidden options, dialogs, fullscreen and returning to the catalog. Keep **Страница** available for site controls the native panel cannot operate.
- **Catalog** — Check search, pagination, empty results, premium filtering and recovery after a failed load. Distinguish DNS errors, redirects, HTTP errors, verification pages and selector mismatches. An HTTP 200 response can still contain a denial page.
- **Playback** — Use a playable clip with visible motion and audio. Confirm picture, advancing time, pause, ten-second seek and resume. If audio plays alone, check the active video element, decoded frames, viewport bounds, clipping ancestors and overlays. Verify the rendered picture. An accepted play command alone proves little.
- **Live site** — Record the device, Android and WebView versions and the observed outcome. Report fixture, emulator and live-site results separately. If a network or regional restriction prevents playback, mark that check as blocked.

## Boundaries and delivery

- Keep catalog and title navigation on the configured HTTPS origin. Preserve TLS validation, disabled WebView file/content access and premium filtering. Respect site verification, payment and regional restrictions.
- Keep cookies, credentials, search terms, full URLs and stream addresses out of logs and public test artifacts. Use synthetic data for fixtures.
- Debug builds allow manual update checks. Signed releases also check at startup. Preserve size, SHA-256, package, version and signer checks, and Android's installation confirmation. Never commit signing keys or expose secrets in logs.
- Before pushing, review the exact diff and target branch. Include only intended files. For GitHub Actions, verify the run belongs to the pushed commit. The **Android TV** workflow uploads the **RezkaTV-debug** artifact.
- Publish a release only when requested. Review `.github/workflows/release.yml` and `.github/package-release.sh` first. A pull request tests packaging with a disposable key. Pushing a matching `v<versionName>` tag triggers signing and publication. Verify both `RezkaTV.apk` and `update.json` before announcing a release.
