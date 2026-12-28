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
        final String host;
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

        @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap icon) {
            Diagnostics.add("Загрузка · " + origin(url));
        }

        @Override public void onPageFinished(WebView view, String url) {
            Diagnostics.add("Загрузка завершена · " + origin(url));
        }

        @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                  WebResourceResponse response) {
            if (request.isForMainFrame()) Diagnostics.add("HTTP " + response.getStatusCode()
                    + " · " + origin(request.getUrl().toString()));
        }

        @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) Diagnostics.add(Diagnostics.error(error.getErrorCode(), error.getDescription()));
        }

        @Override public void onReceivedSslError(WebView view, SslErrorHandler handler,
                                                  android.net.http.SslError error) {
            Diagnostics.add("Ошибка сертификата TLS (" + error.getPrimaryError() + ") · " + origin(error.getUrl()));
            handler.cancel();
        }
    }
}
