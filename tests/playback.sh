#!/bin/sh
# Plays a generated clip in the app on a connected test device or emulator.
set -eu
assets=app/src/androidTest/assets
mkdir -p "$assets"
ffmpeg -loglevel error -y -f lavfi -i testsrc2=size=320x180:rate=12 \
    -f lavfi -i sine=frequency=440:sample_rate=44100 -filter:a volume=0.1 -c:a aac -t 60 \
    -c:v libx264 -profile:v baseline -crf 35 -movflags +faststart "$assets/clip.mp4"
gradle :app:connectedDebugAndroidTest
