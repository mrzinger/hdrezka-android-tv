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
            return request.isForMainFrame() && !host.equals(origin(request.getUrl().toString()));
        }
    }
}
