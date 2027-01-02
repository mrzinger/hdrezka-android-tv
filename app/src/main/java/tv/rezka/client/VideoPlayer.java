package tv.rezka.client;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.*;
import android.widget.FrameLayout;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.*;
import java.io.IOException;
import java.util.Collections;
import org.json.*;

/**
 * Plays a stream the site's page selected in a native view. Answers the same playback commands as
 * window.rezkaTV, in the same format, so the title screen can address either player. UI thread only.
 */
@OptIn(markerClass = UnstableApi.class)
final class VideoPlayer extends FrameLayout {
    interface Failure { void failed(String reason); }

    /** How much video must be loaded to start or continue after a seek, and after running out of data. */
    private static final int START_MILLIS = 1000, RESUME_MILLIS = 3000;
    /** Tests replace this to play generated clips without a network. */
    static DataSource.Factory testSource;
    /**
     * How long to keep reconnecting to a server that doesn't answer. Video servers can drop many connections
     * in a row, and the site's player would wait for the same server. Tests shorten this.
     */
    static long patienceMillis = 90000;
    private final SurfaceView surface;
    private final ExoPlayer player;
    private boolean frame;
    private int requiredMillis = START_MILLIS;
    /** When the player ran out of video, or 0 while it has some. */
    private long waitingSince = SystemClock.elapsedRealtime();

    VideoPlayer(Context context, String url, String host, String agent, long position, float volume,
                ResourceLoads loads, Failure failure) {
        super(context);
        setBackgroundColor(android.graphics.Color.BLACK);
        surface = new SurfaceView(context);
        addView(surface, new LayoutParams(-1, -1, Gravity.CENTER));
        DataSource.Factory source = testSource != null ? testSource : new DefaultHttpDataSource.Factory()
                .setUserAgent(agent)
                .setDefaultRequestProperties(Collections.singletonMap("Referer", host + "/"));
        player = new ExoPlayer.Builder(context)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(source))
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(50000, 50000, START_MILLIS, RESUME_MILLIS).build())
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onRenderedFirstFrame() { frame = true; }
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) requiredMillis = RESUME_MILLIS;
                if (state == Player.STATE_READY || state == Player.STATE_ENDED) waitingSince = 0;
                else if (waitingSince == 0) waitingSince = SystemClock.elapsedRealtime();
            }
            @Override public void onPositionDiscontinuity(Player.PositionInfo from, Player.PositionInfo to, int reason) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) requiredMillis = START_MILLIS;
            }
            @Override public void onVideoSizeChanged(VideoSize size) { fit(); }
            @Override public void onIsPlayingChanged(boolean playing) { surface.setKeepScreenOn(playing); }
            @Override public void onPlayerError(PlaybackException error) {
                // The error can arrive before the player reports that it ran out of video.
                if (waitingSince == 0) waitingSince = SystemClock.elapsedRealtime();
                if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
                        && SystemClock.elapsedRealtime() - waitingSince < patienceMillis) {
                    Diagnostics.add("Свой плеер · сервер видео не отвечает · новая попытка");
                    // Continues from the same position and stays paused if it was.
                    player.prepare();
                } else failure.failed(error.getErrorCodeName());
            }
        });
        player.addAnalyticsListener(new Trace(loads));
        player.setVideoSurfaceView(surface);
        player.setVolume(volume);
        player.setMediaItem(MediaItem.fromUri(url), position);
        player.setPlayWhenReady(true);
        player.prepare();
    }

    /** Reports each step to the debug mode. */
    private static final class Trace implements AnalyticsListener {
        private final ResourceLoads loads;

        Trace(ResourceLoads loads) { this.loads = loads; }

        private static String label(LoadEventInfo info) {
            return ResourceLoads.describe(info.dataSpec.uri.toString(), "файл");
        }

        private static String reason(Throwable error) {
            if (error instanceof HttpDataSource.InvalidResponseCodeException)
                return "HTTP " + ((HttpDataSource.InvalidResponseCodeException) error).responseCode;
            // Messages can contain the stream's address.
            Throwable cause = error.getCause();
            return error.getClass().getSimpleName() + (cause == null ? "" : " · " + cause.getClass().getSimpleName());
        }

        @Override public void onLoadStarted(EventTime time, LoadEventInfo info, MediaLoadData data, int retry) {
            if (Diagnostics.debugging())
                loads.started(info.loadTaskId, label(info) + (retry > 0 ? " · повтор " + retry : ""),
                        SystemClock.uptimeMillis());
        }

        @Override public void onLoadCompleted(EventTime time, LoadEventInfo info, MediaLoadData data) {
            if (Diagnostics.debugging())
                loads.finished(info.loadTaskId, label(info),
                        SystemClock.uptimeMillis() - info.loadDurationMs, info.loadDurationMs, info.bytesLoaded);
        }

        @Override public void onLoadCanceled(EventTime time, LoadEventInfo info, MediaLoadData data) {
            if (Diagnostics.debugging()) loads.cancelled(info.loadTaskId, label(info));
        }

        @Override public void onLoadError(EventTime time, LoadEventInfo info, MediaLoadData data,
                                          IOException error, boolean canceled) {
            if (Diagnostics.debugging()) loads.failed(info.loadTaskId, label(info), reason(error));
        }

        @Override public void onPlaybackStateChanged(EventTime time, int state) {
            Diagnostics.debug("Свой плеер · " + (state == Player.STATE_BUFFERING ? "буферизация"
                    : state == Player.STATE_READY ? "данных достаточно"
                    : state == Player.STATE_ENDED ? "конец видео" : "остановлен"));
        }

        @Override public void onVideoInputFormatChanged(EventTime time, Format format, DecoderReuseEvaluation reuse) {
            Diagnostics.debug("Свой плеер · видео " + format.width + "×" + format.height + " · " + format.codecs);
        }

        @Override public void onAudioInputFormatChanged(EventTime time, Format format, DecoderReuseEvaluation reuse) {
            Diagnostics.debug("Свой плеер · звук " + format.sampleRate + " Гц · " + format.codecs);
        }

        @Override public void onVideoDecoderInitialized(EventTime time, String name, long at, long millis) {
            Diagnostics.debug("Свой плеер · декодер " + name + " · " + millis + " мс");
        }

        @Override public void onDroppedVideoFrames(EventTime time, int count, long millis) {
            Diagnostics.debug("Свой плеер · пропущено кадров: " + count);
        }

        @Override public void onPlayerError(EventTime time, PlaybackException error) {
            Throwable cause = error.getCause();
            Diagnostics.debug("Свой плеер · " + error.getErrorCodeName()
                    + (cause == null ? "" : " · " + reason(cause)));
        }
    }

    private void fit() {
        VideoSize size = player.getVideoSize();
        if (size.width == 0 || size.height == 0 || getWidth() == 0 || getHeight() == 0) return;
        float ratio = size.width * size.pixelWidthHeightRatio / size.height;
        int width = Math.min(getWidth(), Math.round(getHeight() * ratio));
        int height = Math.min(getHeight(), Math.round(getWidth() / ratio));
        LayoutParams bounds = (LayoutParams) surface.getLayoutParams();
        if (bounds.width == width && bounds.height == height) return;
        bounds.width = width;
        bounds.height = height;
        surface.setLayoutParams(bounds);
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // Layout parameters set during a layout pass would be ignored.
        post(this::fit);
    }

    long position() { return player.getCurrentPosition(); }

    float volume() { return player.getVolume(); }

    boolean paused() { return !player.getPlayWhenReady() || player.getPlaybackState() == Player.STATE_ENDED; }

    /** Whether the first picture has appeared. */
    boolean hasFrame() { return frame; }

    void pause() { player.pause(); }

    /** Passes on a copy of the picture, or null when there is none. */
    void copyFrame(java.util.function.Consumer<Bitmap> result) {
        if (!frame || !surface.getHolder().getSurface().isValid()) {
            result.accept(null);
            return;
        }
        Bitmap copy = Bitmap.createBitmap(surface.getWidth(), surface.getHeight(), Bitmap.Config.ARGB_8888);
        PixelCopy.request(surface, copy, status -> result.accept(status == PixelCopy.SUCCESS ? copy : null),
                new android.os.Handler(android.os.Looper.getMainLooper()));
    }

    void release() { player.release(); }

    private long duration() { return player.getDuration() == C.TIME_UNSET ? 0 : player.getDuration(); }

    /** Replaces the page's timing in a status or playback result with this player's. */
    void describe(JSONObject state) throws JSONException {
        long ahead = player.getTotalBufferedDuration();
        state.put("paused", paused());
        state.put("playing", !paused());
        state.put("hasFrame", frame);
        state.put("buffering", !paused() && player.getPlaybackState() == Player.STATE_BUFFERING);
        state.put("bufferedUntil", (position() + ahead) / 1000.0);
        state.put("bufferingPercent", Math.min(100, Math.round(100.0 * ahead / requiredMillis)));
        state.put("position", position() / 1000.0);
        state.put("duration", duration() / 1000.0);
        state.put("width", player.getVideoSize().width);
        state.put("height", player.getVideoSize().height);
        DecoderCounters counters = player.getVideoDecoderCounters();
        state.put("dropped", counters == null ? 0 : counters.droppedBufferCount);
    }

    /** Returns JSON text, like WebView.evaluateJavascript. */
    String run(String command, int value) {
        switch (command) {
            case "hasFrame": return Boolean.toString(frame);
            case "volume":
                int level = Math.max(0, Math.min(100, Math.round(player.getVolume() * 100) + value));
                player.setVolume(level / 100f);
                return Integer.toString(level);
            case "seek":
                if (duration() <= 0) return "false";
                // After the end, the menu shows a pause. Rewinding must not start playback.
                if (paused()) player.pause();
                player.seekTo(Math.max(0, Math.min(duration(), position() + value * 1000L)));
                break;
            case "toggle":
                if (paused()) play();
                else player.pause();
                break;
            case "play": play(); break;
            case "pause": player.pause(); break;
            default: break;
        }
        JSONObject state = new JSONObject();
        try { describe(state); } catch (JSONException impossible) { throw new AssertionError(impossible); }
        return state.toString();
    }

    private void play() {
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
        player.play();
    }
}
