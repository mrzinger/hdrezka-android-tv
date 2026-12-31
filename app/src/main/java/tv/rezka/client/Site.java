package tv.rezka.client;

import android.app.Activity;
import android.webkit.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;

final class Site {
    static String origin(String input) {
        try {
            URI uri = URI.create(input);
            if ("https".equals(uri.getScheme()) && uri.getHost() != null
                    && uri.getRawUserInfo() == null && uri.getPort() == -1)
                return "https://" + uri.getHost().toLowerCase(java.util.Locale.ROOT);
        } catch (IllegalArgumentException ignored) {}
        return "";
    }

    static String script(Activity activity, String name) {
        try (InputStream in = activity.getAssets().open(name + ".js");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int len;
            while ((len = in.read(buf)) != -1) out.write(buf, 0, len);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static WebView browser(Activity activity) {
        WebView view = new WebView(activity);
        WebSettings settings = view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportMultipleWindows(true);
        return view;
    }

    static class Client extends WebViewClient {
        // Null until the page's own scripts have set it up. Otherwise the document and its load times.
        private static final String READABLE = "(() => { const page = performance.getEntriesByType('navigation')[0];" +
                "return location.protocol === 'https:' && page && page.domContentLoadedEventEnd > 0 ?" +
                "[performance.timeOrigin, page.responseStart, page.domContentLoadedEventEnd].map(Math.round)" +
                ".concat(location.origin) : null })()";
        final String host;
        private String document = "";
        private int load;
        Client(String host) { this.host = host; }

        @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            if (!request.isForMainFrame()) return false;
            String target = origin(request.getUrl().toString());
            boolean blocked = !host.equals(target);
            Diagnostics.add((request.isRedirect() ? "Редирект" : "Переход")
                    + (blocked ? " заблокирован · " : " разрешён · ")
                    + (target.isEmpty() ? "недопустимый адрес" : target));
            return blocked;
        }

        /** Runs in the debug mode when a file of the page fails to load. */
        void onResourceFailed(String url, String reason) {
            Diagnostics.debug("✕ " + ResourceLoads.describe(url, "файл") + " · " + reason);
        }

        /** Runs once the page can be read, often long before onPageFinished, which waits for every image. */
        void onPageReadable(WebView view) {}

        /** Runs after Android has ended the page's process. The view no longer works and must be destroyed. */
        void onPageLost(WebView view) {
            if (view.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) view.getParent()).removeView(view);
            view.destroy();
        }

        /** Android closes the whole app unless this returns true. */
        @Override public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            load++;
            Diagnostics.add(detail.didCrash() ? "Сбой процесса страницы" : "Процесс страницы закрыт системой");
            onPageLost(view);
            return true;
        }

        private void awaitReadable(WebView view, int current) {
            // The previous document can still answer, so report each one once. onPageFinished covers a missed page.
            if (current != load || (view.isAttachedToWindow() && view.getWindowVisibility() != android.view.View.VISIBLE))
                return;
            view.evaluateJavascript(READABLE, result -> {
                if (current != load) return;
                if (result == null || "null".equals(result) || result.equals(document)) {
                    view.postDelayed(() -> awaitReadable(view, current), 50);
                    return;
                }
                load++;
                document = result;
                try {
                    org.json.JSONArray times = new org.json.JSONArray(result);
                    if (!host.equals(times.getString(3))) return;
                    Diagnostics.add("Ответ сайта " + Diagnostics.seconds(times.getLong(1))
                            + " · страница готова " + Diagnostics.seconds(times.getLong(2)));
                } catch (org.json.JSONException unexpected) { return; }
                onPageReadable(view);
            });
        }

        @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
            Diagnostics.add("Загрузка · " + origin(url));
            awaitReadable(view, ++load);
        }

        @Override public void onPageFinished(WebView view, String url) {
            load++;
            Diagnostics.add("Загрузка завершена · " + origin(url));
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                  WebResourceResponse response) {
            if (request.isForMainFrame()) Diagnostics.add("HTTP " + response.getStatusCode()
                    + " · " + origin(request.getUrl().toString()));
            else if (Diagnostics.debugging())
                onResourceFailed(request.getUrl().toString(), "HTTP " + response.getStatusCode());
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            String reason = Diagnostics.error(error.getErrorCode(), error.getDescription());
            if (request.isForMainFrame()) Diagnostics.add(reason);
            else if (Diagnostics.debugging()) onResourceFailed(request.getUrl().toString(), reason);
        }

        @Override public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                                  android.net.http.SslError error) {
            Diagnostics.add("Ошибка сертификата TLS (" + error.getPrimaryError() + ") · " + origin(error.getUrl()));
            handler.cancel();
        }
    }
}
