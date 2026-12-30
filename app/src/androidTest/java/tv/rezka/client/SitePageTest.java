package tv.rezka.client;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.GridView;
import android.widget.TextView;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.After;
import org.junit.Test;

/** Opens generated site pages that paint magenta long before they finish loading. The viewer must never see them. */
public class SitePageTest {
    private static final String HOST = "https://fixture.invalid";
    private static final String SITE = "<html><body style=\"margin:0;background:#f0f\">" +
            "<div style=\"height:200vh;background:#f0f\"></div><img src=\"/slow\">";
    private final Instrumentation device = InstrumentationRegistry.getInstrumentation();
    private Activity screen;
    private Fixture site;

    private interface Check { boolean passes(); }

    @After public void close() {
        if (screen != null) device.runOnMainSync(screen::finish);
        preferences().edit().clear().commit();
        device.getTargetContext().getSharedPreferences("player", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void keepsCatalogCoveredAfterVerification() {
        preferences().edit().putString("host", HOST).commit();
        launch(new Intent(device.getTargetContext(), MainActivity.class));
        site = new Fixture("/", "<html><body>Anubis<script>" +
                "setTimeout(() => location.replace('/home'), 5000)</script></body></html>",
                "/home", SITE + "<script src=\"/slow.js\"></script><div class=\"b-content__inline_item\"><div class=\"b-content__inline_item-link\">" +
                "<a href=\"/films/1.html\">Sample</a></div></div></body></html>");
        device.runOnMainSync(() -> {
            find(TextView.class, view -> "Обновить".contentEquals(String.valueOf(view.getContentDescription())))
                    .performClick();
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            // The first request may already have missed the fixture, so replace it.
            web.loadUrl(HOST + "/");
        });
        await("verification page", 30, () -> shown(WebView.class, view -> true));
        await("site page", 30, () -> site.opened);
        awaitCovered("catalog", () -> shown(GridView.class, view -> ((GridView) view).getCount() == 1));
    }

    @Test public void keepsPlayerCoveredWhenAudioOpensAnotherPage() throws Exception {
        // Another test may have left the app's own player selected.
        device.getTargetContext().getSharedPreferences("player", Context.MODE_PRIVATE).edit().clear().commit();
        ByteArrayOutputStream clip = new ByteArrayOutputStream();
        try (InputStream in = device.getContext().getAssets().open("clip.mp4")) {
            byte[] buffer = new byte[8192];
            int length;
            while ((length = in.read(buffer)) != -1) clip.write(buffer, 0, length);
        }
        String player = "<div id='cdnplayer'><video preload='auto' src='data:video/mp4;base64," +
                Base64.encodeToString(clip.toByteArray(), Base64.NO_WRAP) + "'></video></div>";
        site = new Fixture("/title", "<html><body>" + player +
                "<a class=\"b-translator__item active\">First</a>" +
                "<a class=\"b-translator__item\" href=\"/dub\">Second</a></body></html>",
                "/dub", SITE + "<script src=\"/slow.js\"></script>" + player + "</body></html>");
        launch(new Intent(device.getTargetContext(), PlayerActivity.class).putExtra("title", "Sample")
                .putExtra("host", HOST).putExtra("url", HOST + "/title"));
        device.runOnMainSync(() -> {
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            web.loadUrl(HOST + "/title");
        });
        await("player controls", 60, () -> note("OK — пауза"));
        // Start playback to remove the cover, then return to the menu.
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        press(KeyEvent.KEYCODE_BACK);
        await("audio menu", 10, () -> note("Озвучка"));
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        press(KeyEvent.KEYCODE_DPAD_DOWN);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        await("site page", 30, () -> site.opened);
        assertFalse("The site page is on screen. " + trace(), pageVisible());
        assertTrue("The last frame is gone. " + trace(), frameVisible());
        // An impatient viewer presses OK while the page loads.
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        awaitCovered("player controls", () -> site.finished && note("OK — пауза"));
    }

    @Test public void showsCatalogBeforeImagesFinish() {
        preferences().edit().putString("host", HOST).commit();
        launch(new Intent(device.getTargetContext(), MainActivity.class));
        site = new Fixture("/none", "", "/home", SITE + "<div class=\"b-content__inline_item\"><div class=\"b-content__inline_item-link\">" +
                "<a href=\"/films/1.html\">Sample</a></div></div></body></html>");
        device.runOnMainSync(() -> {
            find(TextView.class, view -> "Обновить".contentEquals(String.valueOf(view.getContentDescription())))
                    .performClick();
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            // Hold the page open even though the app skips its images.
            web.getSettings().setBlockNetworkImage(false);
            web.loadUrl(HOST + "/home");
        });
        await("catalog", 30, () -> shown(GridView.class, view -> ((GridView) view).getCount() == 1));
        assertFalse("The catalog waited for the image. " + site.events, site.finished);
    }

    @Test public void preparesPlayerBeforeImagesFinish() {
        device.getTargetContext().getSharedPreferences("player", Context.MODE_PRIVATE).edit().putBoolean("own", true).commit();
        site = new Fixture("/none", "", "/home", SITE + "<div id='cdnplayer'><video preload='none' src='https://fixture.invalid/film.m3u8'>" +
                "</video></div></body></html>");
        launch(new Intent(device.getTargetContext(), PlayerActivity.class).putExtra("title", "Sample")
                .putExtra("host", HOST).putExtra("url", HOST + "/title"));
        device.runOnMainSync(() -> {
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            web.loadUrl(HOST + "/home");
        });
        await("player controls", 30, () -> note("OK — пауза"));
        assertFalse("The player waited for the image. " + site.events, site.finished);
    }

    /** Opens the catalog on a generated page instead of the site. */
    private void openCatalog(String html) {
        preferences().edit().putString("host", HOST).commit();
        launch(new Intent(device.getTargetContext(), MainActivity.class));
        site = new Fixture("/none", "", "/home", html);
        device.runOnMainSync(() -> {
            find(TextView.class, view -> "Обновить".contentEquals(String.valueOf(view.getContentDescription())))
                    .performClick();
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            web.loadUrl(HOST + "/home");
        });
    }

    @Test public void offersNextPageWhenEveryCardIsPaid() {
        openCatalog("<html><body><div class=\"b-content__inline_item\"><i class=\"b-prem_label\"></i>" +
                "<div class=\"b-content__inline_item-link\"><a href=\"/films/1.html\">Sample</a></div></div>" +
                "<a rel=\"next\" href=\"/page/2/\">2</a></body></html>");
        await("empty page", 30, () -> note("Нет бесплатных результатов"));
        await("next page button", 5, () -> shown(TextView.class, view ->
                "Далее".contentEquals(String.valueOf(view.getContentDescription())) && view.hasFocus()));
    }

    @Test public void catalogSurvivesTheEndOfItsPageProcess() {
        openCatalog(SITE + "<script src=\"/slow.js\"></script></body></html>");
        await("site page", 30, () -> site.opened);
        device.runOnMainSync(() -> find(WebView.class, view -> true).loadUrl("chrome://crash"));
        await("message", 20, () -> note("Страница закрыта системой"));
    }

    @Test public void reportsBlockedRedirectOfTitle() {
        launch(new Intent(device.getTargetContext(), PlayerActivity.class).putExtra("title", "Sample")
                .putExtra("host", HOST).putExtra("url", HOST + "/title"));
        site = new Fixture("/none", "", "/moved",
                "<html><body><script>location.href='https://mirror.invalid/title'</script></body></html>");
        device.runOnMainSync(() -> {
            WebView web = find(WebView.class, view -> true);
            site.attach(web);
            web.loadUrl(HOST + "/moved");
        });
        await("message", 20, () -> note("Переход заблокирован"));
        assertTrue("No page button. " + trace(), shown(TextView.class, view ->
                "Страница".contentEquals(((TextView) view).getText()) && view.hasFocus()));
    }

    private void launch(Intent intent) {
        device.setInTouchMode(false);
        screen = device.startActivitySync(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private android.content.SharedPreferences preferences() {
        return device.getTargetContext().getSharedPreferences("MainActivity", Context.MODE_PRIVATE);
    }

    /** Answers two paths with fixtures, holds back an image or script so the second page stays unfinished, and passes events on. */
    private static class Fixture extends WebViewClient {
        private final String first, firstHtml, second, secondHtml;
        private WebViewClient client;
        volatile boolean started, opened, finished;
        final StringBuffer events = new StringBuffer();
        private final long start = SystemClock.elapsedRealtime();

        void log(String event) {
            events.append(SystemClock.elapsedRealtime() - start).append(' ').append(event).append("; ");
        }

        Fixture(String first, String firstHtml, String second, String secondHtml) {
            this.first = first;
            this.firstHtml = firstHtml;
            this.second = second;
            this.secondHtml = secondHtml;
        }

        void attach(WebView web) {
            client = web.getWebViewClient();
            web.setWebViewClient(this);
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String path = request.getUrl().getPath();
            log("request " + path);
            if (first.equals(path)) return html(firstHtml);
            if (second.equals(path)) return html(secondHtml);
            if (!path.startsWith("/slow")) return null;
            return new WebResourceResponse(path.endsWith(".js") ? "text/javascript" : "image/png", null, new InputStream() {
                @Override public int read() {
                    SystemClock.sleep(6000);
                    return -1;
                }
            });
        }

        private static WebResourceResponse html(String text) {
            return new WebResourceResponse("text/html", "UTF-8",
                    new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        }

        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return client.shouldOverrideUrlLoading(view, request);
        }

        @Override public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
            return client.onRenderProcessGone(view, detail);
        }

        @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
            log("started " + url);
            started = true;
            client.onPageStarted(view, url, icon);
            if (url.equals(HOST + second)) opened = true;
        }

        @Override public void onPageFinished(WebView view, String url) {
            log("finished " + url);
            // A replaced load also finishes, without starting a page.
            if (!started) return;
            client.onPageFinished(view, url);
            if (url.equals(HOST + second)) finished = true;
        }
    }

    private String trace() {
        StringBuilder text = new StringBuilder(site == null ? "" : site.events).append("Screen:");
        device.runOnMainSync(() -> find(TextView.class, view -> {
            if (view.isShown()) text.append(" | ").append(((TextView) view).getText());
            return false;
        }));
        return text.toString();
    }

    private void press(int key) {
        device.sendKeyDownUpSync(key);
        SystemClock.sleep(700);
    }

    private boolean note(String text) {
        return shown(TextView.class, view -> ((TextView) view).getText().toString().startsWith(text));
    }

    private boolean shown(Class<? extends View> type, java.util.function.Predicate<View> matches) {
        boolean[] found = {false};
        device.runOnMainSync(() -> found[0] = find(type, view -> view.isShown() && matches.test(view)) != null);
        return found[0];
    }

    private View find(Class<? extends View> type, java.util.function.Predicate<View> matches, View view) {
        if (type.isInstance(view) && matches.test(view)) return view;
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                View match = find(type, matches, ((ViewGroup) view).getChildAt(i));
                if (match != null) return match;
            }
        }
        return null;
    }

    private <T extends View> T find(Class<T> type, java.util.function.Predicate<View> matches) {
        return type.cast(find(type, matches, screen.getWindow().getDecorView()));
    }

    private void awaitCovered(String what, Check check) {
        int[] loading = {0};
        await(what, 40, () -> {
            boolean visible = pageVisible();
            site.log(visible ? "page visible" : "covered");
            assertFalse("The site page is on screen. " + trace(), visible);
            if (!site.finished) loading[0]++;
            return check.passes();
        });
        assertTrue("The page finished too early to check. " + trace(), loading[0] > 2);
    }

    private boolean pageVisible() {
        // The test clip itself contains fewer magenta pixels.
        return pixels(color -> Math.min(Color.red(color), Color.blue(color)) - Color.green(color) > 90) > 2880;
    }

    /** The test clip is mostly saturated color, unlike the app's own screens. */
    private boolean frameVisible() {
        return pixels(color -> Math.max(Color.red(color), Math.max(Color.green(color), Color.blue(color))) -
                Math.min(Color.red(color), Math.min(Color.green(color), Color.blue(color))) > 90) > 7200;
    }

    /** Counts the matching pixels among 14400 on the screen. */
    private int pixels(java.util.function.IntPredicate matches) {
        Bitmap shot = device.getUiAutomation().takeScreenshot();
        if (shot == null) return 0;
        Bitmap pixels = shot.copy(Bitmap.Config.ARGB_8888, false);
        int count = 0;
        for (int row = 0; row < 90; row++) {
            for (int column = 0; column < 160; column++) {
                int color = pixels.getPixel(column * pixels.getWidth() / 160, row * pixels.getHeight() / 90);
                // The player menu dims the page behind it, and the focus highlight lightens it.
                if (matches.test(color)) count++;
            }
        }
        return count;
    }

    private void await(String what, int seconds, Check check) {
        long deadline = SystemClock.elapsedRealtime() + seconds * 1000L;
        while (!check.passes()) {
            if (SystemClock.elapsedRealtime() >= deadline) fail("Timed out waiting for " + what + ". " + trace());
            SystemClock.sleep(100);
        }
    }
}
