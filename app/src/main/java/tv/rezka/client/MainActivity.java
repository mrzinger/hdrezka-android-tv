package tv.rezka.client;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.io.BufferedInputStream;
import java.net.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int MINT = 0xff57e4bd, DARK = 0xff101622, PANEL = 0xff202b3d;
    private final ArrayDeque<String> pages = new ArrayDeque<>();
    private final ThreadPoolExecutor downloads = new ThreadPoolExecutor(
            4, 4, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(100),
            new ThreadPoolExecutor.DiscardOldestPolicy());
    private final LruCache<String, Bitmap> images = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private String host, current, next, parser;
    private WebView browser;
    private GridView grid;
    private TextView status, more, refresh;
    private JSONArray items = new JSONArray();
    private LinearLayout bar;
    private SharedPreferences prefs;
    private int generation;
    private FrameLayout content;
    private AppUpdater updater;

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private void surface(View v, boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(PANEL);
        bg.setCornerRadius(dp(7));
        if (focused) bg.setStroke(dp(3), MINT);
        v.setBackground(bg);
    }

    private TextView action(String name, Runnable run) {
        return action(bar, name, run);
    }

    private TextView action(LinearLayout parent, String name, Runnable run) {
        TextView t = label(name, 15, Color.WHITE);
        t.setFocusable(true);
        t.setPadding(dp(13), 0, dp(13), 0);
        surface(t, false);
        t.setOnFocusChangeListener((v, focus) -> surface(v, focus));
        t.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
        lp.leftMargin = dp(7);
        parent.addView(t, lp);
        return t;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getPreferences(MODE_PRIVATE);
        if (!prefs.getBoolean("hostMigrated", false)) {
            SharedPreferences.Editor migration = prefs.edit();
            if ("https://hdrezka.ag".equals(prefs.getString("host", null))) {
                migration.remove("host");
            }
            migration.putBoolean("hostMigrated", true).apply();
        }
        host = prefs.getString("host", "https://rezka.ag");
        parser = "(() => {" + Site.script(this, "catalog") + "\nreturn catalog(document, location.origin)})()";
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(DARK);
        root.setPadding(dp(36), dp(23), dp(36), dp(18));
        setContentView(root);
        bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(bar, -1, -2);
        TextView logo = label("REZKA  TV", 21, MINT);
        logo.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(logo, new LinearLayout.LayoutParams(0, -2, 1));
        action("Главная", () -> start("/"));
        action("Фильмы", () -> start("/films/"));
        action("Сериалы", () -> start("/series/"));
        action("Поиск", () -> prompt(false));
        refresh = action("Обновить", () -> load(current));
        action("Адрес", () -> prompt(true));
        more = action("Далее →", () -> { pages.push(current); load(next); });
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(row, -1, dp(52));
        status = label("", 15, 0xffb3c1d6);
        row.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        updater = new AppUpdater(this);
        action(row, "Проверить обновления", () -> updater.check(true));
        action(row, "Диагностика", () -> Diagnostics.show(this, host));
        grid = new GridView(this);
        grid.setNumColumns(5);
        grid.setHorizontalSpacing(dp(14));
        grid.setVerticalSpacing(dp(14));
        grid.setSelector(android.R.color.transparent);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            JSONObject item = items.optJSONObject(position);
            if (item != null) startActivity(new Intent(this, PlayerActivity.class)
                    .putExtra("title", item.optString("title")).putExtra("url", item.optString("href")).putExtra("host", host));
        });
        content = new FrameLayout(this);
        content.addView(grid);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        start("/");
        if (state == null && !BuildConfig.DEBUG) updater.check(false);
    }

    @Override protected void onResume() {
        super.onResume();
        updater.resume();
    }

    private void prompt(boolean address) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        if (address) field.setText(host);
        new AlertDialog.Builder(this).setTitle(address ? "HTTPS-адрес сайта" : "Название фильма или сериала")
                .setView(field).setNegativeButton("Отмена", null)
                .setPositiveButton("OK", (d, which) -> {
                    String value = field.getText().toString().trim();
                    if (value.isEmpty()) return;
                    if (address) {
                        String site = Site.origin(value.contains("://") ? value : "https://" + value);
                        if (site.isEmpty()) {
                            Toast.makeText(this, "Нужен корректный HTTPS-адрес", Toast.LENGTH_LONG).show();
                            return;
                        }
                        host = site;
                        prefs.edit().putString("host", host).apply();
                        start("/");
                    } else start("/search/?do=search&subaction=search&q=" + android.net.Uri.encode(value));
                }).show();
    }

    private void start(String path) {
        pages.clear();
        load(host + path);
    }

    private void disposeBrowser() {
        if (browser == null) return;
        WebView old = browser;
        browser = null;
        content.removeView(old);
        grid.setVisibility(View.VISIBLE);
        old.stopLoading();
        old.destroy();
    }

    private void load(String url) {
        if (!host.equals(Site.origin(url))) return;
        int token = ++generation;
        disposeBrowser();
        current = url;
        refresh.requestFocus();
        more.setVisibility(View.GONE);
        grid.setAdapter(null);
        downloads.getQueue().clear();
        status.setText("Загрузка…   " + host);
        Diagnostics.add("Каталог · " + host);
        browser = Site.browser(this);
        browser.setVisibility(View.INVISIBLE);
        content.addView(browser);
        browser.setWebViewClient(new Site.Client(host) {
            private int navigation;
            private int httpError;
            private String lastGate = "";

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                      WebResourceResponse response) {
                super.onReceivedHttpError(view, request, response);
                if (request.isForMainFrame()) httpError = response.getStatusCode();
            }

            private void showPage(WebView view, String message) {
                status.setText((httpError == 0 ? "" : "HTTP " + httpError + " · ") + message);
                if (view.getVisibility() != View.VISIBLE) {
                    grid.setVisibility(View.GONE);
                    view.setVisibility(View.VISIBLE);
                    view.requestFocus();
                }
            }

            @Override public void onPageStarted(WebView view, String link, Bitmap icon) {
                super.onPageStarted(view, link, icon);
                lastGate = "";
                navigation++;
                httpError = 0;
            }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!super.shouldOverrideUrlLoading(view, request)) return false;
                String destination = Site.origin(request.getUrl().toString());
                status.post(() -> {
                    if (view == browser) fail("Переход заблокирован. " + destination);
                });
                return true;
            }

            @Override public void onPageFinished(WebView view, String link) {
                super.onPageFinished(view, link);
                if (view != browser || !host.equals(Site.origin(link))) return;
                readCatalog(view, ++navigation);
            }

            private void readCatalog(WebView view, int page) {
                if (view != browser || page != navigation) return;
                view.evaluateJavascript(parser, json -> {
                    if (view != browser || page != navigation) return;
                    try {
                        JSONObject result = new JSONObject(json);
                        String gate = result.optString("gate");
                        if (!gate.isEmpty() && !gate.equals(lastGate)) {
                            Diagnostics.add("Anubis · " + ("denied".equals(gate) ? "доступ запрещён" :
                                    "error".equals(gate) ? "ошибка проверки" : "проверка браузера"));
                        }
                        lastGate = gate;
                        if ("denied".equals(gate)) {
                            showPage(view, "Anubis · Доступ запрещён. Назад — закрыть.");
                            return;
                        }
                        if ("error".equals(gate)) {
                            showPage(view, "Anubis · Ошибка проверки. Назад — закрыть.");
                            return;
                        }
                        if ("checking".equals(gate)) {
                            showPage(view, "Anubis · Проверка браузера… Назад — закрыть.");
                            status.postDelayed(() -> readCatalog(view, page), 1500);
                            return;
                        }
                        if (httpError != 0 && result.optInt("count") == 0) {
                            showPage(view, "Ошибка сайта. Назад — закрыть.");
                            return;
                        }
                        items = result.getJSONArray("items");
                        Diagnostics.add("Карточек найдено: " + result.optInt("count") + " · показано: " + items.length());
                        next = result.optString("next");
                        if (items.length() == 0) {
                            fail(result.optInt("count") > 0 ? "Нет бесплатных результатов" :
                                    "Ничего не найдено или каталог недоступен. Проверьте адрес.");
                            return;
                        }
                        if (host.equals(Site.origin(next)) && !next.equals(current))
                            more.setVisibility(View.VISIBLE);
                        status.setText("Страница " + (pages.size() + 1) + "     •     " + items.length() + " видео");
                        disposeBrowser();
                        grid.setAdapter(new Cards());
                        grid.requestFocus();
                        grid.setSelection(0);
                    } catch (JSONException e) { fail("Не удалось прочитать каталог"); }
                });
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError error) {
                if (view == browser && req.isForMainFrame()) {
                    String message = Diagnostics.error(error.getErrorCode(), error.getDescription());
                    status.post(() -> {
                        if (view == browser) fail(message);
                    });
                }
            }
        });
        browser.loadUrl(url);
        status.postDelayed(() -> {
            if (token == generation && browser != null && browser.getVisibility() != View.VISIBLE)
                fail("Нет ответа. Обновите страницу или измените адрес.");
        }, 45000);
    }

    private void fail(String message) {
        Diagnostics.add(message);
        status.setText(message);
        disposeBrowser();
    }

    private final class Cards extends BaseAdapter {
        public int getCount() { return items.length(); }
        public JSONObject getItem(int i) { return items.optJSONObject(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View reuse, ViewGroup parent) {
            JSONObject item = getItem(i);
            LinearLayout card = new LinearLayout(MainActivity.this) {
                @Override public void setSelected(boolean selected) {
                    super.setSelected(selected);
                    surface(this, selected);
                }
            };
            surface(card, false);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(6), dp(6), dp(6), dp(7));
            ImageView poster = new ImageView(MainActivity.this);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            poster.setBackgroundColor(0xff162031);
            card.addView(poster, -1, dp(201));
            card.addView(label(item.optString("title"), 15, Color.WHITE), -1, dp(28));
            card.addView(label(item.optString("info"), 12, 0xffb3c1d6), -1, dp(18));
            String url = item.optString("image");
            Bitmap cached = images.get(url);
            if (cached != null) poster.setImageBitmap(cached);
            else if (!Site.origin(url).isEmpty()) downloads.execute(() -> fetch(url, poster));
            return card;
        }
    }

    private void fetch(String url, ImageView poster) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            try (BufferedInputStream stream = new BufferedInputStream(conn.getInputStream())) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                stream.mark(512 * 1024);
                BitmapFactory.decodeStream(stream, null, options);
                if (options.outWidth <= 0 || options.outHeight <= 0) return;
                stream.reset();
                options.inJustDecodeBounds = false;
                options.inSampleSize = 1;
                while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 960)
                    options.inSampleSize *= 2;
                Bitmap bitmap = BitmapFactory.decodeStream(stream, null, options);
                if (bitmap == null) return;
                images.put(url, bitmap);
                runOnUiThread(() -> poster.setImageBitmap(bitmap));
            }
        } catch (java.io.IOException ignored) {
            // Keep the title usable when a cover is missing.
        } finally { if (conn != null) conn.disconnect(); }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
                Diagnostics.show(this, host);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override public void onBackPressed() {
        if (browser != null && browser.getVisibility() == View.VISIBLE) {
            fail("Страница закрыта. Нажмите «Обновить» для повторной загрузки.");
            refresh.requestFocus();
            return;
        }
        if (!pages.isEmpty()) load(pages.pop());
        else if (!current.equals(host + "/")) start("/");
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        generation++;
        disposeBrowser();
        updater.close();
        downloads.shutdownNow();
        super.onDestroy();
    }
}
