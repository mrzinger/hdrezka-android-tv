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
adb logcat -c || true
gradle :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=tv.rezka.client.LoadTimingTest && result=0 || result=$?
adb logcat -d -v raw -s LoadTiming:I | grep -v '^-' | sed 's/^/::notice::/'
gradle :app:installDebug -q
for i in 1 2 3 4; do
    adb shell am force-stop tv.rezka.client
    sleep 2
    echo "::notice::cold start $(adb shell am start -W -n tv.rezka.client/.MainActivity | grep TotalTime)"
    sleep 3
done
exit $result
