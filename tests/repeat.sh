# Temporary: repeat the playback test to catch an intermittent crash.
gradle -q :app:installDebug :app:installDebugAndroidTest
bad=0
for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    adb logcat -c; adb logcat -b crash -c
    adb shell am instrument -w tv.rezka.client.test/androidx.test.runner.AndroidJUnitRunner > out.txt
    if grep -q '^OK (1 test)' out.txt; then echo "REPEAT $i ok"; else
        bad=1; echo "REPEAT $i failed"; head -c 1500 out.txt
        adb logcat -d -b crash | head -80
        adb logcat -d | grep -E 'PlaybackTest|chromium|cr_|Process .* (died|exited)|Killing|lowmemory|libc *:|DEBUG' | tail -70
    fi
done
exit $bad
