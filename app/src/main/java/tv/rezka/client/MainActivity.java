package tv.rezka.client;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.inputmethod.EditorInfo;
import android.view.*;
import android.webkit.*;
import android.widget.*;
import org.json.*;
import java.util.ArrayDeque;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final int MINT = 0xff57e4bd, DARK = 0xff101622, PANEL = 0xff202b3d;
    private static final String BOOKMARKS = "bookmarks:";
    private final ArrayDeque<Place> pages = new ArrayDeque<>();
    private final ThreadPoolExecutor downloads = new ThreadPoolExecutor(
            4, 4, 0, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>(100),
            new ThreadPoolExecutor.DiscardOldestPolicy());
    private String host, current, next, parser;
    private Place place;
    private WebView browser;
    private SearchDialog search;
    private GridView grid;
    private TextView status, more, refresh, saved;
    private Bookmarks bookmarks;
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
        parser = Site.script(this, "catalog");
        bookmarks = Bookmarks.load(this);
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
        action("Поиск", () -> { search = new SearchDialog(); search.show(); });
        saved = action("Закладки", () -> { pages.clear(); load(new Place(BOOKMARKS)); });
        refresh = action("Обновить", () -> load(grid.getAdapter() == null ? place : new Place(current)));
        action("Адрес", this::promptAddress);
        more = action("Далее →", () -> { pages.push(place); load(new Place(next)); });
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(row, -1, dp(52));
        status = label("", 15, 0xffb3c1d6);
        row.addView(status, new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(label("v" + BuildConfig.VERSION_NAME, 13, 0xffb3c1d6));
        updater = new AppUpdater(this);
        action(row, "Проверить обновления", () -> updater.check(true));
        action(row, "Диагностика", () -> Diagnostics.show(this, host));
        grid = new GridView(this);
        grid.setNumColumns(5);
        grid.setHorizontalSpacing(dp(14));
        grid.setVerticalSpacing(dp(14));
        grid.setSelector(android.R.color.transparent);
        grid.setOnItemClickListener((parent, view, position, id) -> {
            place.keep(position, view.getTop(), items);
            openTitle(items.optJSONObject(position));
        });
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            toggleBookmark(items.optJSONObject(position));
            return true;
        });
        grid.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                // The view is missing until the grid lays out a new page.
                if (view != null) place.moved(position, view.getTop(), grid.getNumColumns(), items);
            }

            @Override public void onNothingSelected(AdapterView<?> parent) {}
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
        // The title screen may have changed the list.
        bookmarks = Bookmarks.load(this);
        refreshBookmarks();
    }

    private void toggleBookmark(JSONObject item) {
        if (item == null || !host.equals(Site.origin(item.optString("href")))) return;
        boolean added = bookmarks.toggle(item);
        bookmarks.save(this);
        Toast.makeText(this, added ? "Добавлено в закладки" : "Удалено из закладок", Toast.LENGTH_SHORT).show();
        refreshBookmarks();
    }

    private void refreshBookmarks() {
        if (BOOKMARKS.equals(current)) showBookmarks(grid.getSelectedItemPosition());
        else if (grid.getAdapter() != null) ((Cards) grid.getAdapter()).notifyDataSetChanged();
    }

    private void showBookmarks(int position) {
        items = bookmarks.list(host);
        status.setText(items.length() == 0
                ? "Закладок пока нет. Удерживайте OK на постере, чтобы добавить."
                : "Закладки     •     " + items.length() + " видео");
        if (items.length() == 0 && grid.hasFocus()) saved.requestFocus();
        grid.setAdapter(new Cards());
        grid.setSelection(Math.max(0, Math.min(position, items.length() - 1)));
    }

    private void openTitle(JSONObject item) {
        if (item != null) startActivity(new Intent(this, PlayerActivity.class)
                .putExtra("image", item.optString("image")).putExtra("info", item.optString("info"))
                .putExtra("title", item.optString("title")).putExtra("url", item.optString("href")).putExtra("host", host));
    }

    private String catalogScript() {
        return "(() => {" + parser + "\nreturn catalog(document, location.origin)})()";
    }

    private void promptAddress() {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setText(host);
        new AlertDialog.Builder(this).setTitle("HTTPS-адрес сайта")
                .setView(field).setNegativeButton("Отмена", null)
                .setPositiveButton("OK", (d, which) -> {
                    String value = field.getText().toString().trim();
                    if (value.isEmpty()) return;
                    String site = Site.origin(value.contains("://") ? value : "https://" + value);
                    if (site.isEmpty()) {
                        Toast.makeText(this, "Нужен корректный HTTPS-адрес", Toast.LENGTH_LONG).show();
                        return;
                    }
                    host = site;
                    prefs.edit().putString("host", host).apply();
                    start("/");
                }).show();
    }

    private final class SearchDialog extends Dialog implements TextWatcher {
        private final EditText field = new EditText(MainActivity.this);
        private final LinearLayout matches = new LinearLayout(MainActivity.this);
        private final Runnable lookup = this::suggest;
        private final Runnable timeout = () -> message("Подсказки недоступны");
        private WebView preview;

        SearchDialog() {
            super(MainActivity.this);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            ScrollView scroll = new ScrollView(getContext());
            LinearLayout panel = new LinearLayout(getContext());
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(16), dp(12), dp(16), dp(16));
            panel.setBackgroundColor(DARK);
            scroll.addView(panel);
            field.setSingleLine(true);
            field.setHint("Название фильма или сериала");
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            field.setOnEditorActionListener((v, action, event) -> {
                submit();
                return true;
            });
            panel.addView(field, -1, -2);
            matches.setOrientation(LinearLayout.VERTICAL);
            panel.addView(matches, -1, -2);
            action(panel, "Все результаты", this::submit);
            setContentView(scroll);
            getWindow().setLayout(Math.min(dp(680), getResources().getDisplayMetrics().widthPixels), -2);
            field.addTextChangedListener(this);
            field.requestFocus();
        }

        private String query() { return field.getText().toString().trim(); }

        private String path() {
            return "/search/?do=search&subaction=search&q=" + android.net.Uri.encode(query());
        }

        private void submit() {
            if (query().isEmpty()) return;
            dismiss();
            start(path());
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override public void afterTextChanged(Editable s) {
            cancelLookup();
            matches.removeAllViews();
            if (query().length() >= 2) field.postDelayed(lookup, 350);
        }

        private void cancelLookup() {
            field.removeCallbacks(lookup);
            field.removeCallbacks(timeout);
            if (preview == null) return;
            WebView old = preview;
            preview = null;
            old.stopLoading();
            old.destroy();
        }

        private void message(String text) {
            cancelLookup();
            matches.removeAllViews();
            matches.addView(label(text, 15, 0xffb3c1d6), -1, dp(40));
        }

        private void suggest() {
            message("Поиск…");
            preview = Site.browser(MainActivity.this);
            preview.getSettings().setLoadsImagesAutomatically(false);
            preview.setWebViewClient(new Site.Client(host) {
                @Override public void onPageFinished(WebView view, String url) {
                    if (view != preview || !host.equals(Site.origin(url))) return;
                    readSuggestions(view, 0);
                }

                @Override public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                                          WebResourceResponse response) {
                    if (view == preview && request.isForMainFrame()) message("Подсказки недоступны");
                }

                @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                    if (view == preview && request.isForMainFrame()) message("Подсказки недоступны");
                }
            });
            field.postDelayed(timeout, 10000);
            preview.loadUrl(host + path());
        }

        private void readSuggestions(WebView view, int attempt) {
            if (view != preview) return;
            String script = "(() => {" + parser + "\nreturn suggestions(document, location.origin, " + attempt + ")})()";
            view.evaluateJavascript(script, json -> {
                if (view != preview) return;
                try {
                    JSONObject result = new JSONObject(json);
                    if (result.optBoolean("pending")) {
                        field.postDelayed(() -> readSuggestions(view, attempt + 1), 250);
                    } else if (result.has("gate")) {
                        message("Откройте все результаты для проверки");
                    } else {
                        showMatches(result.getJSONArray("items"));
                    }
                } catch (JSONException e) {
                    message("Подсказки недоступны");
                }
            });
        }

        private void showMatches(JSONArray results) throws JSONException {
            cancelLookup();
            matches.removeAllViews();
            for (int i = 0; i < results.length(); i++) {
                JSONObject item = results.getJSONObject(i);
                if (!host.equals(Site.origin(item.optString("href")))) continue;
                LinearLayout row = new LinearLayout(getContext());
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(6), 0, dp(10), 0);
                row.setFocusable(true);
                surface(row, false);
                row.setOnFocusChangeListener((v, focus) -> surface(v, focus));
                row.setOnClickListener(v -> {
                    dismiss();
                    openTitle(item);
                });
                ImageView poster = new ImageView(getContext());
                poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
                poster.setBackgroundColor(DARK);
                row.addView(poster, dp(20), dp(28));
                Posters.load(item.optString("image"), poster, downloads);

                String title = item.getString("title");
                String subtitle = item.optString("subtitle");
                if (subtitle.isEmpty()) subtitle = item.optString("info");
                SpannableString text = new SpannableString(title + "  " + subtitle);
                text.setSpan(new ForegroundColorSpan(MINT), 0, title.length(), 0);
                TextView name = label("", 15, 0xffcbd4e4);
                name.setText(text);
                name.setPadding(dp(10), 0, dp(8), 0);
                row.addView(name, new LinearLayout.LayoutParams(0, -1, 1));
                String rating = item.optString("rating");
                if (!rating.isEmpty()) {
                    TextView badge = label(rating, 13, Color.WHITE);
                    badge.setTypeface(Typeface.DEFAULT_BOLD);
                    badge.setPadding(dp(5), 0, dp(5), 0);
                    badge.setBackgroundColor(item.optDouble("rating") >= 7 ? 0xff087835 : 0xff505969);
                    row.addView(badge, -2, dp(21));
                }
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(33));
                params.bottomMargin = dp(2);
                matches.addView(row, params);
            }
            if (matches.getChildCount() == 0) message("Нет подсказок");
        }

        @Override protected void onStop() {
            cancelLookup();
            if (search == this) search = null;
            super.onStop();
        }
    }

    @Override protected void onPause() {
        if (search != null) search.dismiss();
        super.onPause();
    }

    private void start(String path) {
        pages.clear();
        load(new Place(host + path));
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

    private void load(Place target) {
        String url = target.url;
        if (BOOKMARKS.equals(url)) {
            generation++;
            disposeBrowser();
            place = target;
            current = url;
            more.setVisibility(View.GONE);
            downloads.getQueue().clear();
            showBookmarks(0);
            if (items.length() == 0) saved.requestFocus();
            else grid.requestFocus();
            return;
        }
        if (!host.equals(Site.origin(url))) return;
        int token = ++generation;
        disposeBrowser();
        place = target;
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
                view.evaluateJavascript(catalogScript(), json -> {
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
                        grid.setSelectionFromTop(place.find(items), place.top());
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
            FrameLayout cover = new FrameLayout(MainActivity.this);
            cover.addView(poster, -1, -1);
            if (bookmarks.contains(item.optString("href"))) {
                TextView badge = label("★", 16, MINT);
                badge.setGravity(Gravity.CENTER);
                badge.setBackgroundColor(0xcc101622);
                badge.setContentDescription("В закладках");
                cover.addView(badge, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP | Gravity.END));
            }
            card.addView(cover, -1, dp(201));
            card.addView(label(item.optString("title"), 15, Color.WHITE), -1, dp(28));
            card.addView(label(item.optString("info"), 12, 0xffb3c1d6), -1, dp(18));
            String url = item.optString("image");
            Posters.load(url, poster, downloads);
            return card;
        }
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
