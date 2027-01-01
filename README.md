# Rezka TV

Watch HDRezka movies and series on Android TV using your remote. **No registration or sign-in required.**

Rezka TV is an unofficial client with a Russian-language interface.

**[Download the APK](https://github.com/mrzinger/hdrezka-android-tv/releases/latest/download/RezkaTV.apk)** · [Install or update](docs/user-guide.md#installing-and-updating-a-release) · [Remote controls](docs/user-guide.md#using-the-remote)

## Features

| Browse and search | Save for later |
| --- | --- |
| Browse posters or search by title. Collapse the sidebar to fit more posters on screen. | Hold OK on a poster to save it to **Закладки**. A star marks each saved title. |
| ![Switching between a labeled sidebar and a wider poster grid](docs/demos/sidebar.gif) | ![Adding and removing a bookmark with a long press of OK](docs/demos/bookmarks.gif) |
| **Check the details** | **Pick an episode** |
| Open **Инфо** to check ratings, see the cast and read the synopsis. | Choose a season and episode. The player shows which one you’re watching. |
| ![Scrolling through ratings and credits in the Инфо panel](docs/demos/details.gif) | ![Series controls with Сезон selected and the current episode above](docs/screenshots/series.png) |
| **Control playback** | **Choose video quality** |
| Press OK to pause or resume. A brief icon confirms the change. Skip ten seconds with Left or Right, or switch tracks under **Озвучка**. | Select a resolution under **Качество**. Try a lower setting if playback keeps stalling. |
| ![Playback timeline with the audio control highlighted](docs/screenshots/player.png) | ![Video quality options from 360p to 1080p](docs/screenshots/quality.png) |

## Playback in 1.6.0

- Select **Плеер: свой** to try the [experimental Android player](docs/user-guide.md#experimental-player). It can start playback and resume after a seek with one second of video buffered. The site player remains the default.
- If the player takes longer than 15 seconds to load, you can keep waiting or choose **Страница** to open the site controls.
- Once the Android player opens a stream, you can still pause and resume if the site loses its player.

## Documentation

- [User guide](docs/user-guide.md) · [Site settings](docs/user-guide.md#site-settings) · [Playback and storage](docs/user-guide.md#playback-and-storage) · [Troubleshooting](docs/user-guide.md#diagnosing-a-failed-page-load)
- [Development](docs/development.md) · [Build and install](docs/development.md#build-and-install) · [Testing](docs/development.md#verification) · [Publishing](docs/development.md#publishing)
