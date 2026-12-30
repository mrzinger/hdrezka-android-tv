package tv.rezka.client;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.*;
import android.widget.FrameLayout;
import androidx.annotation.OptIn;
import androidx.media3.common.*;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import java.util.Collections;
import org.json.*;

/**
 * Plays a stream the site's page selected in a native view. Answers the same playback commands as
 * window.rezkaTV, in the same format, so the title screen can address either player. UI thread only.
 */
@OptIn(markerClass = UnstableApi.class)
final class VideoPlayer extends FrameLayout {
    interface Failure { void failed(String reason); }

    private static final int RESUME_MILLIS = 3000;
    /** Tests replace this to play generated clips without a network. */
    static DataSource.Factory testSource;
    private final SurfaceView surface;
    private final ExoPlayer player;
    private boolean frame;

    VideoPlayer(Context context, String url, String host, String agent, long position, Failure failure) {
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
                        .setBufferDurationsMs(50000, 50000, RESUME_MILLIS, RESUME_MILLIS).build())
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
                .setHandleAudioBecomingNoisy(true)
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onRenderedFirstFrame() { frame = true; }
            @Override public void onVideoSizeChanged(VideoSize size) { fit(); }
            @Override public void onIsPlayingChanged(boolean playing) { surface.setKeepScreenOn(playing); }
            @Override public void onPlayerError(PlaybackException error) { failure.failed(error.getErrorCodeName()); }
        });
        player.setVideoSurfaceView(surface);
        player.setMediaItem(MediaItem.fromUri(url), position);
        player.setPlayWhenReady(true);
        player.prepare();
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

    boolean paused() { return !player.getPlayWhenReady() || player.getPlaybackState() == Player.STATE_ENDED; }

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
        state.put("bufferingPercent", Math.min(100, Math.round(100.0 * ahead / RESUME_MILLIS)));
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
