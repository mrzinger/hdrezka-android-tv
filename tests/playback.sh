#!/bin/sh
# Plays a generated clip in the app on a connected test device or emulator.
set -eu
assets=app/src/androidTest/assets
mkdir -p "$assets"
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=320x180:rate=12 \
    -f lavfi -i sine=frequency=440:sample_rate=44100 -filter:a volume=0.1 -c:a aac -t 60 \
    -c:v libx264 -profile:v baseline -crf 35 -movflags +faststart "$assets/clip.mp4"
# The app's own player gets the same picture as HLS playlists: a film and a shorter episode.
for clip in film:60 episode:30; do
    ffmpeg -loglevel error -y -i "$assets/clip.mp4" -t "${clip#*:}" -c copy -f hls -hls_time 6 \
        -hls_playlist_type vod -hls_segment_filename "$assets/${clip%:*}-%02d.ts" "$assets/${clip%:*}.m3u8"
done
gradle :app:connectedDebugAndroidTest
# Gradle has uninstalled the app. Install it again and check that progress survives the end of its process.
gradle :app:installDebug :app:installDebugAndroidTest
run() {
    adb shell am instrument -w -e class "tv.rezka.client.PlaybackTest#$1" -e phase "$2" -e player "$3" \
        tv.rezka.client.test/androidx.test.runner.AndroidJUnitRunner | tee "$assets/../result.txt"
    grep -q '^OK (1 test)' "$assets/../result.txt" && return
    echo "Failed: $1, $3 player"
    adb logcat -d -t 400
    return 1
}
failed=0
for player in site site site site site site site site own own; do
    adb logcat -c
    adb shell pm clear tv.rezka.client
    run watchesSeriesUntilKilled watch "$player" || { failed=$((failed+1)); continue; }
    adb shell am force-stop tv.rezka.client
    run resumesSeriesAfterRestart resume "$player" || { failed=$((failed+1)); continue; }
    adb logcat -d -s PlaybackTest | grep 'continued at'
done
echo "Restart test failures: $failed"
[ $failed = 0 ]
adb uninstall tv.rezka.client.test
adb uninstall tv.rezka.client
