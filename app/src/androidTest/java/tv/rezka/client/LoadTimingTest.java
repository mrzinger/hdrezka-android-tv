package tv.rezka.client;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.*;
import android.widget.GridView;
import android.widget.TextView;
import androidx.media3.datasource.AssetDataSource;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.ResolvingDataSource;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.junit.After;
import org.junit.Test;

/** Temporary measurements for the loading analysis. Simulated delays, no live site. */
public class LoadTimingTest {
    private static final String HOST = "https://fixture.invalid";
    private static final int SLOW = 3000, IMAGE = 400;
    private final Instrumentation device = InstrumentationRegistry.getInstrumentation();
    private Activity screen;
    private WebView web;

    private static void report(String line) { Log.i("LoadTiming", line); }

    @After public void close() {
        if (screen != null) device.runOnMainSync(screen::finish);
        prefs("MainActivity").edit().clear().commit();
        prefs("player").edit().clear().commit();
        VideoPlayer.testSource = null;
    }

    private android.content.SharedPreferences prefs(String name) {
        return device.getTargetContext().getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    @Test public void catalog() throws Exception {
        prefs("MainActivity").edit().putString("host", HOST).commit();
        launch(new Intent(device.getTargetContext(), MainActivity.class));
        StringBuilder cards = new StringBuilder();
        for (int i = 0; i < 36; i++) cards.append("<div class='b-content__inline_item'><img src='/poster").append(i)
                .append(".png'><div class='b-content__inline_item-link'><a href='/films/").append(i)
                .append(".html'>Film ").append(i).append("</a><div>2024</div></div></div>");
        String plain = "<html><body>" + cards;
        String[][] variants = {
                {"posters only", plain + "</body></html>", ""},
                {"posters only, images off", plain + "</body></html>", "off"},
                {"posters and a 3 s script", plain + "<script async src='/slow.js'></script></body></html>", ""},
                {"posters and a 3 s script, images off", plain + "<script async src='/slow.js'></script></body></html>", "off"}};
        for (String[] variant : variants) for (int run = 0; run < 3; run++) {
            Site site = new Site(variant[1], null);
            device.runOnMainSync(() -> {
                find(TextView.class, v -> "Обновить".contentEquals(String.valueOf(v.getContentDescription()))).performClick();
                web = find(WebView.class, v -> true);
                web.getSettings().setBlockNetworkImage(!variant[2].isEmpty());
                site.attach(web);
                site.start = SystemClock.elapsedRealtime();
                web.loadUrl(HOST + "/page" + SystemClock.elapsedRealtime());
            });
            WebView page = web;
            long parsed = -1, shown = -1;
            while (shown < 0) {
                if (SystemClock.elapsedRealtime() - site.start > 40000) fail("catalog timeout");
                if (parsed < 0 && site.opened) {
                    String[] value = {null};
                    CountDownLatch done = new CountDownLatch(1);
                    device.runOnMainSync(() -> {
                        if (page.getParent() == null) { done.countDown(); return; }
                        page.evaluateJavascript("document.readyState!=='loading'&&document.querySelectorAll('.b-content__inline_item').length",
                                r -> { value[0] = r; done.countDown(); });
                    });
                    done.await(150, TimeUnit.MILLISECONDS);
                    if ("36".equals(value[0])) parsed = SystemClock.elapsedRealtime() - site.start;
                }
                boolean[] ready = {false};
                device.runOnMainSync(() -> {
                    GridView grid = find(GridView.class, v -> true);
                    ready[0] = grid != null && grid.getAdapter() != null && grid.getCount() == 36 && page.getParent() == null;
                });
                if (ready[0]) shown = SystemClock.elapsedRealtime() - site.start;
                SystemClock.sleep(15);
            }
            report("catalog | " + variant[0] + " | cards readable " + parsed + " ms | grid shown " + shown
                    + " ms | page images requested " + site.images.get());
        }
    }

    @Test public void title() throws Exception {
        byte[] clip = asset("clip.mp4");
        for (int slow : new int[]{0, SLOW}) for (int run = 0; run < 3; run++) {
            prefs("player").edit().clear().commit();
            Site site = new Site("<html><body><div id='cdnplayer'><video preload='none' src='/clip.mp4'></video></div>" +
                    (slow == 0 ? "" : "<script async src='/slow.js'></script>") + "</body></html>", clip);
            openTitle(site);
            long parsed = -1, ready = -1;
            while (ready < 0) {
                if (SystemClock.elapsedRealtime() - site.start > 40000) fail("title timeout");
                if (parsed < 0 && site.opened && "true".equals(evaluate("document.readyState!=='loading'&&!!document.querySelector('video')")))
                    parsed = SystemClock.elapsedRealtime() - site.start;
                if (note("OK — пауза")) ready = SystemClock.elapsedRealtime() - site.start;
                SystemClock.sleep(15);
            }
            report("title | slow script " + slow + " ms | page readable " + parsed + " ms | video first requested "
                    + (site.video - site.start) + " ms | controls ready " + ready + " ms");
            device.runOnMainSync(screen::finish);
            SystemClock.sleep(1500);
        }
    }

    @Test public void ownPlayer() throws Exception {
        for (int run = 0; run < 4; run++) {
            prefs("player").edit().putBoolean("own", true).commit();
            DataSource.Factory assets = () -> new AssetDataSource(device.getContext());
            VideoPlayer.testSource = new ResolvingDataSource.Factory(assets, spec ->
                    spec.withUri(android.net.Uri.parse("asset:///" + spec.uri.getLastPathSegment())));
            openTitle(new Site("<html><body><div id='cdnplayer'><video src='https://fixture.invalid/film.m3u8'></video></div></body></html>", null));
            long limit = SystemClock.elapsedRealtime() + 30000;
            while (!note("OK — пауза") && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(50);
            SystemClock.sleep(500);
            long pressed = SystemClock.elapsedRealtime(), opened = -1, frame = -1;
            device.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);
            while (frame < 0) {
                if (SystemClock.elapsedRealtime() - pressed > 30000) fail("own player timeout");
                String[] state = {null};
                device.runOnMainSync(() -> {
                    VideoPlayer video = ((PlayerActivity) screen).video;
                    if (video != null) state[0] = video.run("hasFrame", 0);
                });
                if (opened < 0 && state[0] != null) opened = SystemClock.elapsedRealtime() - pressed;
                if ("true".equals(state[0])) frame = SystemClock.elapsedRealtime() - pressed;
                SystemClock.sleep(10);
            }
            report("own player, no network delay | player created " + opened + " ms | first frame " + frame + " ms after OK");
            device.runOnMainSync(screen::finish);
            SystemClock.sleep(1500);
        }
    }

    /** The app disconnects after every poster and every cached video request. */
    @Test public void connections() throws Exception {
        for (boolean disconnect : new boolean[]{true, false, true, false}) {
            StringBuilder times = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                long start = SystemClock.elapsedRealtime();
                HttpURLConnection conn = (HttpURLConnection) new URL("https://www.gstatic.com/webp/gallery/1.sm.jpg?" + disconnect + i).openConnection();
                conn.setUseCaches(false);
                int status = conn.getResponseCode();
                byte[] buffer = new byte[8192];
                try (InputStream in = conn.getInputStream()) { while (in.read(buffer) != -1) { } }
                finally { if (disconnect) conn.disconnect(); }
                times.append(SystemClock.elapsedRealtime() - start).append(status == 200 ? " " : "(" + status + ") ");
            }
            report("8 small images, " + (disconnect ? "disconnect after each" : "connection kept") + " | ms each: " + times);
        }
    }

    @Test public void webViewCreation() {
        launch(new Intent(device.getTargetContext(), MainActivity.class).putExtra("x", 1));
        for (int i = 0; i < 4; i++) device.runOnMainSync(() -> {
            long start = SystemClock.elapsedRealtime();
            WebView view = tv.rezka.client.Site.browser(screen);
            report("new WebView in a warm process | " + (SystemClock.elapsedRealtime() - start) + " ms");
            view.destroy();
        });
    }

    private void openTitle(Site site) {
        launch(new Intent(device.getTargetContext(), PlayerActivity.class).putExtra("title", "Sample")
                .putExtra("host", HOST).putExtra("url", HOST + "/title"));
        device.runOnMainSync(() -> {
            web = find(WebView.class, v -> true);
            site.attach(web);
            site.start = SystemClock.elapsedRealtime();
            web.loadUrl(HOST + "/title" + site.start);
        });
    }

    private byte[] asset(String name) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = device.getContext().getAssets().open(name)) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    private static class Site extends WebViewClient {
        final String html;
        final byte[] clip;
        final java.util.concurrent.atomic.AtomicInteger images = new java.util.concurrent.atomic.AtomicInteger();
        WebViewClient client;
        volatile long start, video;
        volatile boolean opened;

        Site(String html, byte[] clip) { this.html = html; this.clip = clip; }

        void attach(WebView view) {
            client = view.getWebViewClient();
            view.setWebViewClient(this);
        }

        private static WebResourceResponse late(String type, byte[] body, int delay) {
            return new WebResourceResponse(type, "UTF-8", new ByteArrayInputStream(body) {
                private boolean waited;
                @Override public synchronized int read(byte[] b, int off, int len) {
                    if (!waited) { waited = true; SystemClock.sleep(delay); }
                    return super.read(b, off, len);
                }
            });
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String path = String.valueOf(request.getUrl().getPath());
            if (path.startsWith("/page") || path.startsWith("/title"))
                return late("text/html", html.getBytes(StandardCharsets.UTF_8), 300);
            if (path.startsWith("/poster")) {
                images.incrementAndGet();
                return late("image/png", new byte[0], IMAGE);
            }
            if (path.equals("/slow.js")) return late("text/javascript", new byte[0], SLOW);
            if (path.equals("/clip.mp4") && clip != null) {
                if (video == 0) video = SystemClock.elapsedRealtime();
                return late("video/mp4", clip, 0);
            }
            return null;
        }

        @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
            opened = url.contains("/page") || url.matches(".*/title\\d+");
            client.onPageStarted(view, url, icon);
        }

        @Override public void onPageFinished(WebView view, String url) {
            if (opened) client.onPageFinished(view, url);
        }
    }

    private String evaluate(String script) throws Exception {
        BlockingQueue<String> result = new ArrayBlockingQueue<>(1);
        device.runOnMainSync(() -> web.evaluateJavascript(script, v -> result.add(String.valueOf(v))));
        return result.poll(10, TimeUnit.SECONDS);
    }

    private void launch(Intent intent) {
        device.setInTouchMode(false);
        screen = device.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private boolean note(String text) {
        boolean[] found = {false};
        device.runOnMainSync(() -> found[0] = find(TextView.class, v -> v.isShown()
                && ((TextView) v).getText().toString().startsWith(text)) != null);
        return found[0];
    }

    private <T extends View> T find(Class<T> type, java.util.function.Predicate<View> matches) {
        return type.cast(find(type, matches, screen.getWindow().getDecorView()));
    }

    private static View find(Class<? extends View> type, java.util.function.Predicate<View> matches, View view) {
        if (type.isInstance(view) && matches.test(view)) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View match = find(type, matches, ((ViewGroup) view).getChildAt(i));
            if (match != null) return match;
        }
        return null;
    }
}
