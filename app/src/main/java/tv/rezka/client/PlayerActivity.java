package tv.rezka.client;

import android.app.Activity;
import android.app.AlertDialog;
import org.json.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.webkit.*;
import android.widget.*;

public class PlayerActivity extends Activity {
    private static final String PLAYBACK_HINT = "OK — пауза    ← → — 10 секунд    ↑ ↓ — громкость    Назад — меню";
    private static final String LOADING_HINT = "Загрузка плеера…";
    private static final String SLOW_HINT = "Загрузка плеера… Подождите или выберите «Страница».";
    private static final String NO_RESPONSE = "Нет ответа. Откройте «Страница» для проверки.";
    private static final String MEDIA_ERROR = "Видео не загрузилось. Откройте «Страница» для проверки.";
    private static final String PAUSED_HINT = "OK — выбрать    ← → — меню    ↑ ↓ — громкость";
    private static final String DETAILS_HINT = "↑ ↓ — листать    ← → — меню    OK  или  Назад — скрыть";
    private WebView web;
    private LinearLayout loading;
    private TextView episodeLabel, panelEpisode;
    private ImageView poster;
    /** The last frame of the video being replaced by another audio track or quality. */
    private ImageView still;
    /** Confirms a pause or resume, like seekLabel confirms a seek. */
    private ImageView stateBadge;
    private long posterDeadline;
    private final Runnable checkFrame = this::checkFrame;
    private FrameLayout root;
    private View cursor, fullscreen;
    private WebChromeClient.CustomViewCallback close;
    private float density;
    /** The app's own player while it shows the video, otherwise null. */
    VideoPlayer video;
    private TextView playerChoice;
    private boolean ownPlayer, ownFailed, opening, reopen;
    private int openGeneration, pagePosition;
    private long resumeAt;
    /** The season and episode resumeAt belongs to, or null if the episode can't have changed. */
    private JSONArray resumeEpisode;
    /** The volume of the app's own player. It continues in the next episode, audio track or quality. */
    private float volume = 1;
    private final ResourceLoads loads = new ResourceLoads(SystemClock::uptimeMillis, Diagnostics::debug);
    private final Runnable trace = this::trace;
    /** Lists the files being loaded while the debug mode is on. */
    private TextView debugPanel;
    private String traceScript, videoState = "";
    private static final int SAVE_MILLIS = 5000;
    /** How long a title page may take to answer, as in the catalog. */
    private static final int PAGE_TIMEOUT = 45000;
    /** The latest place in this title, or null before the first playback. */
    private Progress progress;
    /** Whether to return to the saved place, and whether the viewer has started playback since. */
    private boolean restoreSaved, started;
    private final Runnable save = this::saveRegularly;
    private final Runnable hide = () -> cursor.setVisibility(View.INVISIBLE);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent().getStringExtra("url");
        String host = getIntent().getStringExtra("host");
        if (url == null || host == null || host.isEmpty() || !host.equals(Site.origin(url))) {
            finish();
            return;
        }
        Diagnostics.load(this);
        progress = Progress.load(this, url);
        restoreSaved = progress != null;
        density = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        Diagnostics.add("Плеер · " + host);
        web = Site.browser(this);
        // WebView applies the playback policy to the document at navigation time.
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        root.addView(web, -1, -1);
        loading = new LinearLayout(this);
        loading.setOrientation(LinearLayout.VERTICAL);
        loading.setBackgroundColor(0xff101622);
        root.addView(loading, -1, -1);
        episodeLabel = text("", 22);
        episodeLabel.setGravity(Gravity.CENTER);
        episodeLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        episodeLabel.setVisibility(View.GONE);
        loading.addView(episodeLabel, -1, dp(60));
        poster = new ImageView(this);
        poster.setScaleType(ImageView.ScaleType.FIT_CENTER);
        loading.addView(poster, -1, -1);
        Posters.load(getIntent().getStringExtra("image"), poster, task -> new Thread(task).start());
        still = new ImageView(this);
        still.setScaleType(ImageView.ScaleType.FIT_CENTER);
        still.setBackgroundColor(Color.BLACK);
        still.setVisibility(View.GONE);
        root.addView(still, -1, -1);
        cursor = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(0xff57e4bd);
        dot.setStroke(Math.round(2 * density), Color.BLACK);
        cursor.setBackground(dot);
        int size = Math.round(14 * density);
        root.addView(cursor, size, size);
        cursor.setVisibility(View.INVISIBLE);
        web.setFocusable(false);
        buildPanel();
        buildPlaybackOverlay();
        buildDebugPanel();
        String script = Site.script(this, "player");
        traceScript = Site.script(this, "trace");
        web.setWebViewClient(new Site.Client(host) {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (!Diagnostics.debugging()) return VideoRequests.intercept(getCacheDir(), host, request);
                String link = request.getUrl().toString();
                String label = ResourceLoads.describe(link, "файл");
                long asked = SystemClock.uptimeMillis();
                runOnUiThread(() -> {
                    if (request.isForMainFrame()) loads.clear(asked);
                    else if (link.startsWith("http")) loads.started(link, label, asked);
                });
                WebResourceResponse response = VideoRequests.intercept(getCacheDir(), host, request);
                if (response != null) Diagnostics.debug("Кэш видео · " + label + " · HTTP " + response.getStatusCode()
                        + " · " + (SystemClock.uptimeMillis() - asked) + " мс");
                return response;
            }

            @Override void onResourceFailed(String link, String reason) {
                loads.failed(link, ResourceLoads.describe(link, "файл"), reason);
            }

            @Override public void onPageStarted(WebView view, String link, android.graphics.Bitmap icon) {
                navigation++;
                hideDetails();
                if (opening) reopen = true;
                closeVideo();
                ownFailed = false;
                labelPlayer();
                pausedMenu = false;
                beginLoading();
                clearPlaybackOverlay();
                super.onPageStarted(view, link, icon);
                if (!pointer) coverPage();
            }
            @Override void onPageReadable(WebView view) { install(view); }

            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!super.shouldOverrideUrlLoading(view, request)) return false;
                String destination = Site.origin(request.getUrl().toString());
                root.post(() -> {
                    if (web != null && !ready && !pointer) unavailable("Переход заблокирован. " + destination);
                });
                return true;
            }

            @Override void onPageLost(WebView view) { pageLost(); }

            @Override public void onPageFinished(WebView view, String link) {
                super.onPageFinished(view, link);
                if (host.equals(Site.origin(link))) install(view);
            }

            /** The script ignores a second run in the same document. */
            private void install(WebView view) {
                view.evaluateJavascript(restoreScript() + script, ignored -> {
                    if (isDestroyed() || web == null) return;
                    if (pointer) web.evaluateJavascript("window.rezkaTV && window.rezkaTV('page')", null);
                    else refreshPanel();
                });
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) unavailable(Diagnostics.error(error.getErrorCode(), error.getDescription()));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                fullscreen = view;
                close = callback;
                root.addView(view, -1, -1);
                buffering.bringToFront();
                playbackTimeline.bringToFront();
                seekLabel.bringToFront();
                stateBadge.bringToFront();
                volumeLabel.bringToFront();
                debugPanel.bringToFront();
                cursor.bringToFront();
                if (pointer) move(0, 0, true);
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
            @Override public boolean onConsoleMessage(ConsoleMessage message) {
                // The text can contain addresses, so record only where the error happened.
                if (Diagnostics.debugging() && message.messageLevel() == ConsoleMessage.MessageLevel.ERROR)
                    Diagnostics.debug("Ошибка на странице · " + ResourceLoads.describe(String.valueOf(message.sourceId()), "страница")
                            + " · строка " + message.lineNumber());
                return super.onConsoleMessage(message);
            }
        });
        web.loadUrl(url);

    }

    private final String[] groups = {"Озвучка", "Сезон", "Серия", "Качество"};
    private final TextView[] choices = new TextView[groups.length];
    private LinearLayout panel;
    private TextView play, details, note, bookmark, original, seekLabel, volumeLabel;
    private LinearLayout detailsOverlay;
    private ScrollView detailsScroll;
    private GradientDrawable panelShade;
    private Timeline panelTimeline, playbackTimeline;
    private LinearLayout buffering;
    private TextView bufferingLabel;
    private ProgressBar bufferingProgress;
    private final Runnable checkBuffering = this::checkBuffering;
    private int overlayGeneration, volumeGeneration, navigation;
    private HorizontalScrollView controls;
    private JSONArray episodeChoices, restoreEpisode;
    private JSONObject restorePlayback;
    private long loadingSince, mediaErrorSince, loadStarted, playStarted;
    private boolean pointer, ready, resumed, pausedMenu;
    private final Runnable poll = this::refreshPanel;

    private int dp(int size) { return Math.round(density * size); }

    private TextView text(String value, int size) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(Color.WHITE);
        t.setTextSize(size);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    private void setIcon(TextView button, int icon) {
        android.graphics.drawable.Drawable image = icon == 0 ? null : getDrawable(icon);
        if (image != null) image.setBounds(0, 0, dp(16), dp(16));
        button.setCompoundDrawablesRelative(image, null, null, null);
    }

    private TextView button(LinearLayout row, String name, int icon, Runnable action) {
        TextView t = text(name, 14);
        t.setCompoundDrawablePadding(dp(6));
        setIcon(t, icon);
        t.setFocusableInTouchMode(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setOnClickListener(v -> action.run());
        View.OnFocusChangeListener highlight = (v, focus) -> {
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(8));
            background.setColor(focus ? 0xff57e4bd : 0xff273349);
            t.setBackground(background);
            int color = focus ? 0xff101622 : Color.WHITE;
            t.setTextColor(color);
            t.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
            if (t == details) updateDetailsHint();
        };
        t.setOnFocusChangeListener(highlight);
        highlight.onFocusChange(t, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(38));
        lp.rightMargin = dp(6);
        row.addView(t, lp);
        return t;
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.BOTTOM);
        panel.setPadding(dp(36), 0, dp(36), dp(28));
        panelShade = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22000000, 0x66000000, 0xff090e19});
        panel.setBackground(panelShade);
        TextView title = text(getIntent().getStringExtra("title"), 27);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panel.addView(title, -1, dp(42));
        panelEpisode = text("", 18);
        panelEpisode.setTextColor(0xffccd7e9);
        panelEpisode.setVisibility(View.GONE);
        panel.addView(panelEpisode, -1, dp(30));
        panelTimeline = new Timeline();
        panel.addView(panelTimeline, -1, -2);
        note = text(LOADING_HINT, 15);
        note.setTextColor(0xffccd7e9);
        panel.addView(note, -1, dp(38));
        LinearLayout row = new LinearLayout(this);
        controls = new HorizontalScrollView(this);
        controls.setHorizontalScrollBarEnabled(false);
        controls.addView(row, -2, -2);
        panel.addView(controls, -1, -2);
        play = button(row, "Смотреть", R.drawable.menu_play, () -> control("play", 0));
        details = button(row, "Инфо", R.drawable.menu_info, this::toggleDetails);
        for (int i = 0; i < groups.length; i++) {
            final int group = i;
            choices[i] = button(row, groups[i], i == 3 ? R.drawable.menu_quality : 0, () -> choose(group));
            choices[i].setMaxWidth(dp(220));
            choices[i].setVisibility(View.GONE);
        }
        bookmark = button(row, "", 0, this::toggleBookmark);
        labelBookmark(Bookmarks.load(this).contains(getIntent().getStringExtra("url")));
        ownPlayer = settings().getBoolean("own", false);
        playerChoice = button(row, "", R.drawable.menu_tv, this::togglePlayer);
        labelPlayer();
        original = button(row, "Страница", R.drawable.menu_address, () -> {
            hideDetails();
            restoreEpisode = null;
            restorePlayback = null;
            restoreSaved = false;
            started = true;
            reopen = false;
            resumeAt = 0;
            closeVideo();
            hidePoster();
            pointer = true;
            panel.setVisibility(View.GONE);
            web.evaluateJavascript("window.rezkaTV && window.rezkaTV('page')", null);
            move(0, 0, true);
            Toast.makeText(this, "Стрелки — курсор     OK — нажать     Назад — меню", Toast.LENGTH_SHORT).show();
        });
        root.addView(panel, -1, -1);
        beginLoading();
    }

    private android.content.SharedPreferences settings() { return getSharedPreferences("player", MODE_PRIVATE); }

    /** Tells player.js where to return to on the first page. Later pages follow the viewer's choices. */
    private String restoreScript() {
        if (!restoreSaved) return "window.rezkaRestore = null;\n";
        try {
            return "window.rezkaRestore = " + new JSONObject()
                    .put("keys", new JSONArray().put(progress.audio).put(progress.season).put(progress.episode))
                    .put("position", progress.resumeAt() / 1000.0) + ";\n";
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    /** The page has moved the site's player to the saved place. The app's own player starts there. */
    private void finishRestoring(JSONObject state) {
        if (!restoreSaved) return;
        restoreSaved = false;
        Progress current = read(state, 0, 0);
        if (ownPlayer && !ownFailed && current != null && current.sameVideo(progress)) resumeAt = progress.resumeAt();
    }

    /** Returns null while a season is open without a selected episode. */
    private static Progress read(JSONObject state, double position, double duration) {
        JSONArray keys = state.optJSONArray("keys");
        if (keys == null || (!keys.optString(1).isEmpty() && keys.optString(2).isEmpty())) return null;
        return new Progress(keys.optString(0), keys.optString(1), keys.optString(2), position, duration);
    }

    private void saveRegularly() {
        saveProgress();
        root.removeCallbacks(save);
        if (resumed) root.postDelayed(save, SAVE_MILLIS);
    }

    /** Saves the position once playback has started. Browsing episodes doesn't lose the previous place. */
    private void saveProgress() {
        if (!started || opening || reopen || (!ready && !pointer)) return;
        // The app's own player can close before the page answers.
        JSONObject own = video == null ? null : new JSONObject();
        try {
            if (own != null) video.describe(own);
        } catch (JSONException impossible) { throw new AssertionError(impossible); }
        long pending = resumeAt;
        web.evaluateJavascript("window.rezkaTV && window.rezkaTV('progress')", result -> {
            try {
                JSONObject state = new JSONObject(result);
                JSONObject source = own != null ? own : state;
                double position = own == null && pending > 0 ? pending / 1000.0 : source.optDouble("position", 0);
                Progress current = read(state, position, source.optDouble("duration", 0));
                if (current == null || position <= 0) return;
                progress = current;
                current.save(this, getIntent().getStringExtra("url"));
            } catch (JSONException ignored) { /* The page is loading. */ }
        });
    }

    /** The saved place belongs to one episode. A new translation can open a different one. */
    private void checkResumeEpisode(JSONArray current) {
        if (resumeEpisode == null || current == null || resumeEpisode.toString().equals(current.toString())) return;
        resumeAt = 0;
        resumeEpisode = null;
    }

    private void labelPlayer() {
        playerChoice.setText(!ownPlayer ? R.string.player_site
                : ownFailed ? R.string.player_site_fallback : R.string.player_own);
    }

    /** Records the active player and its state, then opens the log. */
    private void showDiagnostics() {
        String host = getIntent().getStringExtra("host");
        String name = video != null ? "свой" : "сайта";
        playback("playback", 0, result -> {
            if (isDestroyed() || isFinishing()) return;
            try {
                JSONObject state = new JSONObject(result);
                double ahead = Math.max(0, state.optDouble("bufferedUntil", 0) - state.optDouble("position", 0));
                Diagnostics.add(getString(R.string.player_state, name, state.optInt("width"),
                        state.optInt("height"), ahead, state.optInt("dropped")));
            } catch (JSONException ignored) { /* Embedded player or no video. */ }
            Diagnostics.show(this, host, this::trace);
        });
    }

    private void togglePlayer() {
        ownPlayer = !ownPlayer;
        ownFailed = false;
        reopen = false;
        settings().edit().putBoolean("own", ownPlayer).apply();
        labelPlayer();
        if (video != null || opening) {
            if (video != null) resumeAt = video.position();
            closeVideo();
            showPoster();
        } else if (resumeAt == 0 && pagePosition > 0) resumeAt = pagePosition * 1000L;
        refreshPanel();
    }

    private void showPoster() {
        poster.removeCallbacks(checkFrame);
        posterDeadline = 0;
        loading.setVisibility(View.VISIBLE);
    }

    private void closeVideo() {
        openGeneration++;
        opening = false;
        if (video == null) return;
        root.removeView(video);
        volume = video.volume();
        video.release();
        video = null;
        loads.dropOwnPlayer();
    }

    private void openVideo() {
        closeVideo();
        opening = true;
        Diagnostics.debug("Свой плеер · поиск адреса видео");
        findSource(++openGeneration, true);
    }

    /** Waits until the page has an address for the selected options, then plays it natively. */
    private void findSource(int generation, boolean first) {
        web.evaluateJavascript("window.rezkaTV && window.rezkaTV('source'," + first + ")", result -> {
            if (isDestroyed() || generation != openGeneration) return;
            if (!resumed) {
                opening = false;
                return;
            }
            JSONObject source;
            try {
                source = new JSONObject(result);
            } catch (JSONException none) {
                opening = false;
                if ("\"blocked\"".equals(result)) showPanel(false);
                else useSitePlayer("нет адреса видео");
                return;
            }
            if (source.optBoolean("pending")) {
                root.postDelayed(() -> { if (generation == openGeneration) findSource(generation, false); }, 250);
                return;
            }
            opening = false;
            checkResumeEpisode(source.optJSONArray("episode"));
            resumeEpisode = null;
            Diagnostics.add("Свой плеер · открытие");
            Diagnostics.debug("Адрес видео · " + ResourceLoads.describe(source.optString("url"), "файл"));
            video = new VideoPlayer(this, source.optString("url"), getIntent().getStringExtra("host"),
                    web.getSettings().getUserAgentString(), resumeAt, volume, loads, reason -> {
                // Let the player finish reporting the error before releasing it.
                root.post(() -> { if (!isDestroyed() && generation == openGeneration) useSitePlayer(reason); });
            });
            root.addView(video, root.indexOfChild(web) + 1, new FrameLayout.LayoutParams(-1, -1));
            if (panel.getVisibility() != View.VISIBLE) buffering.postDelayed(checkBuffering, 500);
            else refreshPanel();
        });
    }

    private void useSitePlayer(String reason) {
        Diagnostics.add("Свой плеер · " + reason + " · включён плеер сайта");
        boolean play = video == null || !video.paused();
        if (video != null && video.position() > 0) resumeAt = video.position();
        closeVideo();
        ownFailed = true;
        labelPlayer();
        Toast.makeText(this, R.string.player_fallback, Toast.LENGTH_LONG).show();
        boolean menu = panel.getVisibility() == View.VISIBLE;
        if (play && ready && !menu) control("play", 0);
        else refreshPanel();
    }

    /** Sends a playback command to whichever player shows the video. */
    private void playback(String command, int value, ValueCallback<String> callback) {
        if (video != null) callback.onReceiveValue(video.run(command, value));
        else web.evaluateJavascript("window.rezkaTV && window.rezkaTV('" + command + "'," + value + ")", callback);
    }

    private TextView detailText(String value, int size, int color) {
        TextView label = text(value, size);
        label.setSingleLine(false);
        label.setEllipsize(null);
        label.setTextColor(color);
        label.setShadowLayer(dp(4), 0, dp(1), Color.BLACK);
        label.setPadding(0, 0, 0, dp(8));
        return label;
    }

    private boolean scrollingDetails() {
        return detailsScroll != null && details.hasFocus() &&
                (detailsScroll.canScrollVertically(-1) || detailsScroll.canScrollVertically(1));
    }

    private void showHint(String hint) { note.setText(Hint.of(this, hint)); }

    private void updateDetailsHint() {
        if (scrollingDetails() && ready) showHint(DETAILS_HINT);
        else if (DETAILS_HINT.contentEquals(note.getText())) showHint(pausedMenu ? PAUSED_HINT : PLAYBACK_HINT);
    }

    private void hideDetails() {
        if (detailsOverlay == null) return;
        panel.removeView(detailsOverlay);
        panel.setBackground(panelShade);
        detailsOverlay = null;
        detailsScroll = null;
        updateDetailsHint();
    }

    private void toggleDetails() {
        if (detailsOverlay != null) {
            hideDetails();
            return;
        }
        // Share the title panel so the poster, timeline and focused control stay in place.
        detailsOverlay = new LinearLayout(this);
        detailsOverlay.setOrientation(LinearLayout.VERTICAL);
        detailsOverlay.setPadding(0, dp(36), 0, dp(12));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(panel.getWidth() * 40 / 100, 0, 1);
        bounds.gravity = Gravity.RIGHT;
        panel.addView(detailsOverlay, 0, bounds);
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00090e19, 0x00090e19, 0x00090e19, 0x99090e19, 0xaa090e19, 0xaa090e19});
        panel.setBackground(new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{panelShade, shade}));

        TextView heading = detailText("ИНФОРМАЦИЯ", 14, 0xff57e4bd);
        heading.setLetterSpacing(0.12f);
        detailsOverlay.addView(heading);
        ScrollView scroll = new ScrollView(this);
        detailsScroll = scroll;
        scroll.setFocusable(false);
        scroll.setScrollbarFadingEnabled(false);
        detailsOverlay.addView(scroll, -1, -1);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, dp(8), 0);
        scroll.addView(body, -1, -2);
        body.addView(detailText("Загрузка…", 17, Color.WHITE));
        body.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            boolean overflow = body.getHeight() > scroll.getHeight();
            heading.setText(Hint.of(this, overflow ? "ИНФОРМАЦИЯ   ↑ ↓" : "ИНФОРМАЦИЯ"));
            updateDetailsHint();
        });
        readDetails(scroll, body, 40);
    }

    private void readDetails(ScrollView scroll, LinearLayout body, int retries) {
        if (detailsScroll != scroll || !resumed || isDestroyed() || isFinishing()) return;
        web.evaluateJavascript("window.rezkaTV && window.rezkaTV('details')", result -> {
            if (detailsScroll != scroll || !resumed || isDestroyed() || isFinishing()) return;
            JSONObject data = null;
            try {
                if (result != null) data = new JSONObject(result);
            } catch (JSONException ignored) { /* Script not installed yet. */ }
            if (retries > 0 && (data == null || data.optBoolean("pending"))) {
                scroll.postDelayed(() -> readDetails(scroll, body, retries - 1), 250);
                return;
            }
            body.removeAllViews();
            String info = getIntent().getStringExtra("info");
            String original = data == null ? "" : data.optString("original");
            JSONArray lines = data == null ? null : data.optJSONArray("lines");
            if (info != null && info.matches("[0-9]{4}.*")) {
                String year = " (" + info.substring(0, 4) + ")";
                if (original.endsWith(year)) original = original.substring(0, original.length() - year.length());
            }
            if (original.equals(getIntent().getStringExtra("title"))) original = "";
            if (!original.isEmpty()) {
                TextView subtitle = detailText(original, 22, Color.WHITE);
                subtitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                body.addView(subtitle);
            }
            if (info != null && !info.trim().isEmpty())
                body.addView(detailText(info.replace(", ", "  ·  ").replace(" - ...", "–…"), 17, Color.WHITE));
            else if (original.isEmpty() && (lines == null || lines.length() == 0))
                body.addView(detailText("Сведения пока недоступны.", 17, Color.WHITE));
            if (lines == null || lines.length() == 0) return;
            View divider = new View(this);
            divider.setBackgroundColor(0x33ffffff);
            body.addView(divider, -1, dp(1));
            for (int i = 0; i < lines.length(); i++) {
                String line = lines.optString(i);
                int split = line.indexOf(':');
                if (split < 1) continue;
                String value = line.substring(split + 1).trim();
                LinearLayout row = new LinearLayout(this);
                row.setPadding(0, dp(8), 0, 0);
                TextView label = detailText(line.substring(0, split), 16, 0xffb7c8de);
                TextView content = detailText(value, 17, Color.WHITE);
                if (value.length() > 60) {
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.addView(label, -1, -2);
                    row.addView(content, -1, -2);
                } else {
                    row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
                    row.addView(content, new LinearLayout.LayoutParams(0, -2, 2));
                }
                body.addView(row);
            }
        });
    }

    private void toggleBookmark() {
        Bookmarks bookmarks = Bookmarks.load(this);
        JSONObject item = new JSONObject();
        try {
            item.put("href", getIntent().getStringExtra("url"));
            for (String key : new String[]{"title", "info", "image"})
                item.put(key, getIntent().getStringExtra(key));
        } catch (JSONException e) { throw new IllegalStateException(e); }
        labelBookmark(bookmarks.toggle(item));
        bookmarks.save(this);
    }

    private void labelBookmark(boolean saved) {
        bookmark.setText(saved ? "В закладках" : "В закладки");
        setIcon(bookmark, saved ? R.drawable.menu_bookmark : R.drawable.menu_bookmark_add);
    }

    private class Timeline extends LinearLayout {
        private final TextView position = text("", 15);
        private final ProgressBar progress = new ProgressBar(PlayerActivity.this, null,
                android.R.attr.progressBarStyleHorizontal);

        Timeline() {
            super(PlayerActivity.this);
            setOrientation(VERTICAL);
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff57e4bd));
            progress.setSecondaryProgressTintList(android.content.res.ColorStateList.valueOf(0xffb6c4dc));
            addView(position, -1, dp(24));
            addView(progress, -1, dp(12));
            setVisibility(GONE);
        }

        void update(JSONObject state, boolean paused) {
            int elapsed = state.optInt("position");
            int duration = state.optInt("duration");
            setVisibility(paused || duration > 0 ? VISIBLE : GONE);
            progress.setVisibility(duration > 0 ? VISIBLE : GONE);
            String times = timestamp(elapsed);
            if (duration > 0) times += "   /   " + timestamp(duration);
            position.setText(paused ? "Пауза     " + times : times);
            if (duration <= 0) return;
            progress.setMax(duration);
            progress.setSecondaryProgress(state.optInt("bufferedUntil"));
            progress.setProgress(elapsed);
        }
    }

    private void buildPlaybackOverlay() {
        buffering = new LinearLayout(this);
        buffering.setGravity(Gravity.CENTER);
        buffering.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable backdrop = new GradientDrawable();
        backdrop.setColor(0xcc090e19);
        backdrop.setCornerRadius(dp(8));
        buffering.setBackground(backdrop);
        ProgressBar spinner = new ProgressBar(this);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(0xff57e4bd));
        buffering.addView(spinner, dp(28), dp(28));
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(12), 0, 0, 0);
        bufferingLabel = text("", 18);
        column.addView(bufferingLabel, -1, -2);
        bufferingProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bufferingProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff57e4bd));
        column.addView(bufferingProgress, -1, dp(12));
        buffering.addView(column, dp(210), -2);
        buffering.setVisibility(View.GONE);
        root.addView(buffering, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        playbackTimeline = new Timeline();
        playbackTimeline.setPadding(dp(36), dp(40), dp(36), dp(28));
        playbackTimeline.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0xcc090e19}));
        root.addView(playbackTimeline, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        seekLabel = text("", 21);
        seekLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        seekLabel.setGravity(Gravity.CENTER);
        stateBadge = new ImageView(this);
        stateBadge.setPadding(dp(34), dp(34), dp(34), dp(34));
        for (View view : new View[]{seekLabel, stateBadge}) {
            GradientDrawable badge = new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(0xaa090e19);
            view.setBackground(badge);
            view.setVisibility(View.GONE);
            root.addView(view, new FrameLayout.LayoutParams(dp(124), dp(124), Gravity.CENTER));
        }

        volumeLabel = text("", 18);
        volumeLabel.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xcc090e19);
        background.setCornerRadius(dp(8));
        volumeLabel.setBackground(background);
        volumeLabel.setVisibility(View.GONE);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, dp(48), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = dp(28);
        volumeLabel.setPadding(dp(20), 0, dp(20), 0);
        root.addView(volumeLabel, params);
    }

    private void buildDebugPanel() {
        debugPanel = text("", 13);
        debugPanel.setSingleLine(false);
        debugPanel.setTextColor(0xffd7e2f2);
        debugPanel.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xcc090e19);
        background.setCornerRadius(dp(8));
        debugPanel.setBackground(background);
        debugPanel.setVisibility(View.GONE);
        // The details take the right side of the screen.
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                getResources().getDisplayMetrics().widthPixels / 2, -2, Gravity.TOP | Gravity.START);
        params.leftMargin = dp(36);
        params.topMargin = dp(24);
        root.addView(debugPanel, params);
    }

    private boolean loadingVideo() {
        return !ready || opening || (video != null && !video.hasFrame()) || buffering.getVisibility() == View.VISIBLE
                || (posterDeadline != 0 && loading.getVisibility() == View.VISIBLE);
    }

    /** Collects the page's requests and shows them while the video loads. Runs only in the debug mode. */
    private void trace() {
        root.removeCallbacks(trace);
        if (web == null || !resumed || isDestroyed()) return;
        if (!Diagnostics.debugging()) {
            debugPanel.setVisibility(View.GONE);
            loads.clear(SystemClock.uptimeMillis());
            return;
        }
        int generation = loads.generation();
        web.evaluateJavascript(traceScript, result -> {
            // A report requested before the list was cleared belongs to the previous video.
            if (isDestroyed() || !Diagnostics.debugging() || generation != loads.generation()) return;
            long now = SystemClock.uptimeMillis();
            try {
                JSONObject page = new JSONObject(result);
                JSONArray finished = page.getJSONArray("loads");
                for (int i = 0; i < finished.length(); i++) {
                    JSONObject load = finished.getJSONObject(i);
                    String link = load.getString("url");
                    loads.finished(link, ResourceLoads.describe(link, ResourceLoads.initiator(load.optString("type"))),
                            now - load.optLong("ago"), load.optLong("time"), load.optLong("size"));
                }
                String state = describeVideos(page);
                if (!state.equals(videoState)) Diagnostics.debug(state);
                videoState = state;
            } catch (JSONException ignored) { /* The page is being replaced. */ }
        });
        boolean show = loadingVideo() && !pointer;
        if (show) {
            debugPanel.setText(loads.text());
            if (debugPanel.getVisibility() != View.VISIBLE) debugPanel.bringToFront();
        }
        debugPanel.setVisibility(show ? View.VISIBLE : View.GONE);
        root.postDelayed(trace, 500);
    }

    private static String describeVideos(JSONObject page) throws JSONException {
        JSONArray videos = page.getJSONArray("videos");
        StringBuilder text = new StringBuilder("Видео на странице: " + videos.length()
                + " · встроенных страниц: " + page.optInt("frames"));
        for (int i = 0; i < videos.length(); i++) {
            JSONObject state = videos.getJSONObject(i);
            text.append(" · ").append(state.optInt("width")).append('×').append(state.optInt("height"))
                    .append(", readyState ").append(state.optInt("ready"))
                    .append(", networkState ").append(state.optInt("network"))
                    .append(state.optBoolean("paused") ? ", пауза" : ", играет");
            if (state.optInt("error") != 0) text.append(", ошибка ").append(state.optInt("error"));
        }
        return text.toString();
    }

    private void adjustVolume(int delta) {
        int generation = ++volumeGeneration;
        playback("volume", delta, result -> {
            if (isDestroyed() || !resumed || generation != volumeGeneration) return;
            try {
                volumeLabel.setText(getString(R.string.volume_level, Integer.parseInt(result)));
            } catch (NumberFormatException ignored) {
                volumeLabel.setText("Громкость недоступна · Откройте «Страница»");
            }
            flash(volumeLabel, 1000);
        });
    }

    private void flash(View view, int holdMillis) {
        stopFlash(view);
        view.setVisibility(View.VISIBLE);
        view.setAlpha(1f);
        // A start delay of the animation would be skipped when animations are off in the system settings.
        Runnable fade = () -> view.animate().alpha(0f).setDuration(380)
                .withEndAction(() -> view.setVisibility(View.GONE)).start();
        view.setTag(fade);
        view.postDelayed(fade, holdMillis);
    }

    private void stopFlash(View view) {
        view.removeCallbacks((Runnable) view.getTag());
        view.animate().cancel();
    }

    private void flashState(int icon, String description) {
        stateBadge.setImageResource(icon);
        stateBadge.setContentDescription(description);
        stateBadge.bringToFront();
        flash(stateBadge, 300);
    }

    private void updatePlaybackOverlay(String command, int seconds, JSONObject state) throws JSONException {
        if (state.getBoolean("paused")) {
            showPanel(true);
            if ("pause".equals(command) || "toggle".equals(command)) flashState(R.drawable.menu_pause, "Пауза");
            return;
        }
        clearPlaybackOverlay();
        buffering.postDelayed(checkBuffering, 500);
        // While the first frame loads, the poster already answers the button.
        if (("play".equals(command) || "toggle".equals(command)) && loading.getVisibility() != View.VISIBLE)
            flashState(R.drawable.menu_play, "Воспроизведение");
        if (seconds == 0) return;
        playbackTimeline.update(state, false);
        seekLabel.setText(getString(R.string.seek_offset, seconds > 0 ? "+" : "−", Math.abs(seconds)));
        seekLabel.setTranslationX(root.getWidth() * (seconds > 0 ? 0.28f : -0.28f));
        flash(seekLabel, 300);
        flash(playbackTimeline, 1200);
    }

    private void clearPlaybackOverlay() {
        overlayGeneration++;
        volumeGeneration++;
        buffering.removeCallbacks(checkBuffering);
        buffering.setVisibility(View.GONE);
        for (View view : new View[]{playbackTimeline, seekLabel, stateBadge, volumeLabel}) {
            stopFlash(view);
            view.setVisibility(View.GONE);
        }
    }

    private void checkBuffering() {
        int generation = overlayGeneration;
        playback("playback", 0, result -> {
            if (isDestroyed() || !resumed || generation != overlayGeneration) return;
            boolean waiting = false;
            try {
                JSONObject state = new JSONObject(result);
                waiting = state.optBoolean("buffering");
                if (waiting) {
                    int percent = state.optInt("bufferingPercent");
                    bufferingLabel.setText(getString(R.string.buffering_progress, percent));
                    bufferingProgress.setProgress(percent);
                }
                if (playbackTimeline.getVisibility() == View.VISIBLE)
                    playbackTimeline.update(state, state.optBoolean("paused"));
            } catch (JSONException ignored) { /* Embedded player or no video. */ }
            buffering.setVisibility(waiting ? View.VISIBLE : View.GONE);
            buffering.postDelayed(checkBuffering, waiting ? 250 : 500);
        });
    }

    private void showPanel(boolean paused) {
        saveProgress();
        pausedMenu = paused;
        clearPlaybackOverlay();
        pointer = false;
        cursor.setVisibility(View.INVISIBLE);
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        volumeLabel.bringToFront();
        // A navigation in page mode may still be loading. Keep its hint and timeout.
        if (ready) {
            showHint(paused ? PAUSED_HINT : PLAYBACK_HINT);
            play.requestFocus();
        } else if (controls.isShown()) original.requestFocus();
        refreshPanel();
    }

    private String timestamp(int seconds) {
        return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private void beginLoading() {
        panel.removeCallbacks(poll);
        // A choice can open another page. Its load time starts with the choice.
        if (ready || loadStarted == 0) loadStarted = SystemClock.uptimeMillis();
        ready = false;
        pausedMenu = false;
        loadingSince = SystemClock.uptimeMillis();
        mediaErrorSince = 0;
        controls.setVisibility(View.GONE);
        panelTimeline.setVisibility(View.GONE);
        panelEpisode.setVisibility(View.GONE);
        episodeLabel.setVisibility(View.GONE);
        note.setText(LOADING_HINT);
    }

    private void unavailable(String message) {
        note.setText(message);
        for (View button : new View[]{play, details, bookmark, playerChoice}) button.setVisibility(View.GONE);
        for (View choice : choices) choice.setVisibility(View.GONE);
        controls.setVisibility(View.VISIBLE);
        original.requestFocus();
    }

    private void refreshPanel() {
        panel.removeCallbacks(poll);
        if (!resumed || panel.getVisibility() != View.VISIBLE) return;
        int page = navigation;
        String status = "window.rezkaTV && window.rezkaTV('status'," + restoreEpisode + ","
                + restorePlayback + "," + (ownPlayer && !ownFailed) + "," + (video != null) + ")";
        web.evaluateJavascript(status, result -> {
            if (page != navigation || isDestroyed() || !resumed || panel.getVisibility() != View.VISIBLE) return;
            boolean starting = false;
            try {
                JSONObject state = new JSONObject(result);
                if (!state.getBoolean("ready")) {
                    if (ready) beginLoading();
                    long now = SystemClock.uptimeMillis();
                    boolean restoring = state.optBoolean("restoring");
                    if (restoring) loadingSince = now;
                    // The site can replace a failed source while setting up the player.
                    if (restoring || !state.optBoolean("mediaError")) mediaErrorSince = 0;
                    else if (mediaErrorSince == 0) mediaErrorSince = now;
                    if (state.optBoolean("regionBlocked")) unavailable(getString(R.string.region_blocked));
                    else if (state.optBoolean("paidOnly")) unavailable("Нет доступного варианта без подписки.");
                    else if (mediaErrorSince != 0 && now - mediaErrorSince >= 5000) unavailable(MEDIA_ERROR);
                    else if (MEDIA_ERROR.contentEquals(note.getText()) || NO_RESPONSE.contentEquals(note.getText())
                            || (now - loadingSince >= 15000 && LOADING_HINT.contentEquals(note.getText())))
                        unavailable(SLOW_HINT);
                    panel.removeCallbacks(poll);
                    panel.postDelayed(poll, 350);
                    return;
                }
                restoreEpisode = null;
                restorePlayback = null;
                episodeChoices = state.optJSONArray("episodeChoices");
                checkResumeEpisode(episodeChoices);
                pagePosition = state.optInt("position");
                finishRestoring(state);
                if (video != null) video.describe(state);
                else if (resumeAt > 0 && !state.optBoolean("playing")) {
                    // Show where playback will continue.
                    state.put("position", resumeAt / 1000.0);
                    if (state.optDouble("duration", 0) <= 0 && progress != null) state.put("duration", progress.duration);
                }
                String label = state.optString("episodeLabel");
                panelEpisode.setText(label);
                panelEpisode.setVisibility(label.isEmpty() ? View.GONE : View.VISIBLE);
                // Reveal the new video soon after it starts.
                starting = still.getVisibility() == View.VISIBLE && (reopen || opening || state.optBoolean("playing"));
                // The page's own video doesn't end the wait for the app's player.
                if (state.optBoolean("hasFrame") && !reopen && !opening) hidePoster();
                else if (loading.getVisibility() == View.VISIBLE) {
                    episodeLabel.setText(label);
                    episodeLabel.setVisibility(label.isEmpty() ? View.GONE : View.VISIBLE);
                }
                int duration = state.optInt("duration");
                int elapsed = state.optInt("position");
                if (pausedMenu && state.optBoolean("playing")) {
                    pausedMenu = false;
                    showHint(PLAYBACK_HINT);
                }
                panelTimeline.update(state, pausedMenu);
                play.setText(state.optBoolean("playing") ? "К видео" :
                        pausedMenu || (elapsed > 0 && elapsed < duration) ? "Продолжить" : "Смотреть");
                if (!ready) {
                    ready = true;
                    Diagnostics.add("Плеер готов через "
                            + Diagnostics.seconds(SystemClock.uptimeMillis() - loadStarted));
                    for (View button : new View[]{play, details, bookmark, playerChoice}) button.setVisibility(View.VISIBLE);
                    controls.setVisibility(View.VISIBLE);
                    showHint(scrollingDetails() ? DETAILS_HINT : PLAYBACK_HINT);
                    if (detailsOverlay == null) play.requestFocus();
                }
                if (reopen) {
                    reopen = false;
                    openVideo();
                }
                JSONArray counts = state.getJSONArray("groups");
                JSONArray selected = state.getJSONArray("selected");
                for (int i = 0; i < choices.length; i++) {
                    String name = selected.optString(i);
                    choices[i].setText(name.isEmpty() ? groups[i] : groups[i] + (i == 0 ? ": " : " ") + name);
                    if (counts.optInt(i) == 0 && choices[i].hasFocus()) play.requestFocus();
                    choices[i].setVisibility(counts.optInt(i) > 0 ? View.VISIBLE : View.GONE);
                }
            } catch (JSONException ignored) {
                // Navigation can finish after the first poll. A page that never opens has no script to report it.
                if (!ready && LOADING_HINT.contentEquals(note.getText())
                        && SystemClock.uptimeMillis() - loadingSince >= PAGE_TIMEOUT)
                    unavailable(NO_RESPONSE);
            }
            panel.removeCallbacks(poll);
            panel.postDelayed(poll, starting ? 350 : 1800);
        });
    }

    private void choose(int group) {
        int page = navigation;
        web.evaluateJavascript("window.rezkaTV('list'," + group + ")", result -> {
            if (isFinishing() || isDestroyed() || !ready || page != navigation) return;
            try {
                JSONArray labels = new JSONArray(result);
                if (labels.length() == 0) return;
                String[] names = new String[labels.length()];
                int selected = 0;
                for (int i = 0; i < names.length; i++) {
                    names[i] = labels.getString(i);
                    if (names[i].startsWith("✓")) selected = i;
                }
                AlertDialog picker = new AlertDialog.Builder(this).setTitle(groups[group])
                        .setSingleChoiceItems(names, selected, (dialog, index) -> {
                            dialog.dismiss();
                            if (!ready || page != navigation || names[index].startsWith("✓")) return;
                            beginLoading();
                            int selection = ++navigation;
                            boolean episode = group == 1 || group == 2;
                            restoreEpisode = resumeEpisode = episode ? null : episodeChoices;
                            if (episode) {
                                resumeAt = 0;
                                dropFrame();
                                change(group, index, selection);
                            } else holdFrame(selection, () -> change(group, index, selection));
                        }).create();
                ListView list = picker.getListView();
                list.setFocusableInTouchMode(true);
                picker.setOnKeyListener((dialog, key, event) -> {
                    if (key != KeyEvent.KEYCODE_DPAD_CENTER && key != KeyEvent.KEYCODE_ENTER) return false;
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                        int index = list.getSelectedItemPosition();
                        if (index < 0) index = list.getCheckedItemPosition();
                        if (index >= 0) list.performItemClick(null, index, list.getItemIdAtPosition(index));
                    }
                    return true;
                });
                picker.show();
                list.requestFocus();
                list.setSelection(selected);
            } catch (JSONException ignored) { refreshPanel(); }
        });
    }

    /** Remembers the playback state, closes the app's player and selects the option on the page. */
    private void change(int group, int index, int selection) {
        boolean episode = group == 1 || group == 2;
        Diagnostics.debug("Выбор · " + groups[group] + " · вариант " + (index + 1));
        loads.clear(SystemClock.uptimeMillis());
        if (video != null) {
            if (!episode) resumeAt = video.position();
            reopen = episode || !video.paused();
            closeVideo();
            showPoster();
        }
        if (episode || (ownPlayer && !ownFailed)) {
            pick(group, index, selection);
            return;
        }
        // Keep this in the activity because audio changes can replace the document.
        playback("playback", 0, value -> {
            if (isDestroyed() || !resumed || selection != navigation) return;
            try {
                JSONObject state = new JSONObject(value);
                restorePlayback = new JSONObject()
                        .put("position", state.getDouble("position"))
                        .put("paused", state.getBoolean("paused"));
                if (ownPlayer) resumeAt = Math.round(state.getDouble("position") * 1000);
                pick(group, index, selection);
            } catch (JSONException ignored) {
                refreshPanel();
            }
        });
    }

    /** Covers the player with the frame on screen until the next video starts, then runs the change. */
    private void holdFrame(int selection, Runnable change) {
        // Before the first playback the poster stays. During another switch the earlier frame does.
        if (loading.getVisibility() == View.VISIBLE) {
            change.run();
            return;
        }
        java.util.function.Consumer<android.graphics.Bitmap> hold = frame -> {
            if (isDestroyed() || !resumed || selection != navigation) return;
            if (frame != null) {
                exitFullscreen();
                still.setImageBitmap(frame);
                still.setVisibility(View.VISIBLE);
                showPoster();
            }
            change.run();
        };
        if (video != null) video.copyFrame(hold);
        else web.evaluateJavascript("window.rezkaTV && window.rezkaTV('frame')", result -> hold.accept(readFrame(result)));
    }

    /** Decodes the page's data URL. Returns null if the page kept the frame itself or has none. */
    private static android.graphics.Bitmap readFrame(String result) {
        String prefix = "data:image/jpeg;base64,";
        try {
            String url = new JSONArray("[" + result + "]").optString(0);
            if (!url.startsWith(prefix)) return null;
            byte[] image = android.util.Base64.decode(url.substring(prefix.length()), android.util.Base64.DEFAULT);
            return android.graphics.BitmapFactory.decodeByteArray(image, 0, image.length);
        } catch (JSONException | IllegalArgumentException invalid) { return null; }
    }

    private void dropFrame() {
        still.setVisibility(View.GONE);
        still.setImageDrawable(null);
    }

    private void pick(int group, int index, int selection) {
        // A failed own player gets another try after the choice, so the page prepares for it as well.
        web.evaluateJavascript("window.rezkaTV('pick'," + group + "," + index + "," + ownPlayer + ")", picked -> {
            if (isDestroyed() || !resumed || pointer || selection != navigation) return;
            if ("true".equals(picked)) {
                ownFailed = false;
                labelPlayer();
                if (group == 1 || group == 2) showPoster();
            } else {
                restoreEpisode = null;
                restorePlayback = null;
            }
            refreshPanel();
        });
    }

    /** Hides a page the site opened, such as another audio track, until its player is ready. */
    private void coverPage() {
        exitFullscreen();
        showPoster();
        if (panel.getVisibility() != View.VISIBLE) showPanel(false);
        else refreshPanel();
        note.setText(LOADING_HINT);
    }

    private void hidePoster() {
        poster.removeCallbacks(checkFrame);
        loading.setVisibility(View.GONE);
        dropFrame();
    }

    private void checkFrame() {
        if (!resumed || loading.getVisibility() != View.VISIBLE) return;
        int page = navigation;
        playback("hasFrame", 0, result -> {
            if (page != navigation || !resumed || isDestroyed() || loading.getVisibility() != View.VISIBLE) return;
            if ("true".equals(result)) Diagnostics.add("Первый кадр через "
                    + Diagnostics.seconds(SystemClock.uptimeMillis() - playStarted));
            // An embedded player may expose no video element. Leave its controls accessible.
            if (!"false".equals(result) || SystemClock.uptimeMillis() >= posterDeadline) hidePoster();
            else poster.postDelayed(checkFrame, 100);
        });
    }

    private void control(String command, int seconds) {
        Diagnostics.debug("Команда · " + command + (seconds == 0 ? "" : " " + seconds) + (ready ? "" : " · плеер не готов"));
        if (!ready) {
            // Pressing OK again on Страница would open a page that is still loading.
            if (!LOADING_HINT.contentEquals(note.getText())) original.requestFocus();
            return;
        }
        hideDetails();
        panel.setVisibility(View.GONE);
        if (loading.getVisibility() == View.VISIBLE && posterDeadline == 0) {
            boolean hasArtwork = still.getVisibility() == View.VISIBLE || poster.getDrawable() != null
                    || episodeLabel.getVisibility() == View.VISIBLE;
            if (hasArtwork && ("play".equals(command) || "toggle".equals(command))) {
                posterDeadline = SystemClock.uptimeMillis() + 30000;
                poster.postDelayed(checkFrame, 100);
            } else hidePoster();
        }
        if (opening) return;
        boolean starts = "play".equals(command) || "toggle".equals(command);
        if (starts) {
            started = true;
            playStarted = SystemClock.uptimeMillis();
        }
        if (starts && ownPlayer && !ownFailed && video == null) {
            openVideo();
            return;
        }
        int generation = ++overlayGeneration;
        buffering.removeCallbacks(checkBuffering);
        // The site's player takes over at the position the app's player reached.
        boolean takeOver = starts && video == null && resumeAt > 0;
        int value = takeOver ? (int) (resumeAt / 1000) : seconds;
        if (takeOver) resumeAt = 0;
        playback(takeOver ? "play" : command, value, result -> {
            if (isDestroyed() || !resumed || pointer || generation != overlayGeneration) return;
            if (result != null && result.startsWith("{")) {
                try {
                    updatePlaybackOverlay(command, seconds, new JSONObject(result));
                    return;
                } catch (JSONException ignored) { /* Fall back to site controls. */ }
            }
            if ("playback".equals(command)) return;
            if (!"seek".equals(command)) clearPlaybackOverlay();
            else buffering.postDelayed(checkBuffering, 500);
            if ("\"blocked\"".equals(result)) {
                showPanel(false);
                return;
            }
            if ("play".equals(command) || "toggle".equals(command)) {
                move(0, 0, true);
                click();
                cursor.setVisibility(View.INVISIBLE);
            } else {
                Toast.makeText(this, "Управление доступно через «Страница»", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void exitFullscreen() {
        if (fullscreen == null) return;
        root.removeView(fullscreen);
        fullscreen = null;
        close.onCustomViewHidden();
    }

    private void move(int dx, int dy, boolean center) {
        float maxX = root.getWidth() - cursor.getWidth();
        float maxY = root.getHeight() - cursor.getHeight();
        float x = center ? maxX / 2 : cursor.getX() + dx;
        float y = center ? maxY / 2 : cursor.getY() + dy;
        if (!center && fullscreen == null && (y < 0 || y > maxY)) web.scrollBy(0, dy * 4);
        cursor.setX(Math.max(0, Math.min(maxX, x)));
        cursor.setY(Math.max(0, Math.min(maxY, y)));
        cursor.setVisibility(View.VISIBLE);
        cursor.removeCallbacks(hide);
        cursor.postDelayed(hide, 3000);
    }

    private void click() {
        long time = SystemClock.uptimeMillis();
        View target = fullscreen == null ? web : fullscreen;
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action,
                    cursor.getX() + cursor.getWidth()/2f, cursor.getY() + cursor.getHeight()/2f, 0);
            event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
            target.dispatchTouchEvent(event);
            event.recycle();
        }
        move(0, 0, false);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (web == null) return super.dispatchKeyEvent(event);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        int key = event.getKeyCode();
        if (!pointer && key != KeyEvent.KEYCODE_MENU) {
            boolean watching = panel.getVisibility() != View.VISIBLE;
            if (!ready) {
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_VOLUME_UP ||
                        key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_VOLUME_MUTE ||
                        (controls.isShown() && (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER)))
                    return super.dispatchKeyEvent(event);
                return true;
            }
            if ((key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) && scrollingDetails()) {
                if (down) detailsScroll.smoothScrollBy(0, key == KeyEvent.KEYCODE_DPAD_UP ? -dp(80) : dp(80));
                return true;
            }
            if ((watching || pausedMenu) && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN)) {
                if (down) adjustVolume(key == KeyEvent.KEYCODE_DPAD_UP ? 5 : -5);
                return true;
            }
            if (!watching && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if (down) {
                    View[] buttons = {play, details, choices[0], choices[1], choices[2], choices[3], bookmark, playerChoice, original};
                    int index = 0;
                    for (int i = 0; i < buttons.length; i++) {
                        if (buttons[i].hasFocus()) index = i;
                    }
                    int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    do {
                        index = (index + direction + buttons.length) % buttons.length;
                    } while (buttons[index].getVisibility() != View.VISIBLE);
                    buttons[index].requestFocus();
                }
                return true;
            }
            String command = null;
            int seconds = 0;
            switch (key) {
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: command = "toggle"; break;
                case KeyEvent.KEYCODE_MEDIA_PLAY: command = "play"; break;
                case KeyEvent.KEYCODE_MEDIA_PAUSE: command = "pause"; break;
                case KeyEvent.KEYCODE_MEDIA_REWIND: command = "seek"; seconds = -10; break;
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: command = "seek"; seconds = 10; break;
                default:
                    if (!watching) return super.dispatchKeyEvent(event);
                    switch (key) {
                        case KeyEvent.KEYCODE_DPAD_CENTER:
                        case KeyEvent.KEYCODE_ENTER: command = "toggle"; break;
                        case KeyEvent.KEYCODE_DPAD_LEFT: command = "seek"; seconds = -10; break;
                        case KeyEvent.KEYCODE_DPAD_RIGHT: command = "seek"; seconds = 10; break;
                        default: return super.dispatchKeyEvent(event);
                    }
            }
            if (down && (event.getRepeatCount() == 0 || seconds != 0)) control(command, seconds);
            return true;
        }
        int step = Math.round(density * (event.getRepeatCount() > 4 ? 25 : 8));
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_MENU:
                if (down && event.getRepeatCount() == 0)
                    showDiagnostics();
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT: if (down) move(-step, 0, false); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: if (down) move(step, 0, false); break;
            case KeyEvent.KEYCODE_DPAD_UP: if (down) move(0, -step, false); break;
            case KeyEvent.KEYCODE_DPAD_DOWN: if (down) move(0, step, false); break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (down && event.getRepeatCount() == 0) click();
                break;
            default: return super.dispatchKeyEvent(event);
        }
        return true;
    }

    @Override public void onBackPressed() {
        if (fullscreen != null) exitFullscreen();
        else if (detailsOverlay != null) hideDetails();
        else if (panel != null && panel.getVisibility() != View.VISIBLE) showPanel(false);
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        resumed = false;
        Diagnostics.debug("Экран видео · приостановлен");
        hideDetails();
        if (web != null) {
            root.removeCallbacks(save);
            saveProgress();
            clearPlaybackOverlay();
            panel.removeCallbacks(poll);
            if (opening) closeVideo();
            if (video != null) video.pause();
            web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(v=>v.pause())", null);
            if (posterDeadline != 0) hidePoster();
            web.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (web != null) {
            web.onResume();
            root.postDelayed(save, SAVE_MILLIS);
            if (ready && !pointer && panel.getVisibility() != View.VISIBLE) control("playback", 0);
            else refreshPanel();
            trace();
        }
    }

    private void closePage() {
        cursor.removeCallbacks(hide);
        root.removeCallbacks(trace);
        debugPanel.setVisibility(View.GONE);
        exitFullscreen();
        closeVideo();
        root.removeView(web);
        web.destroy();
        web = null;
    }

    /** Android ended the page's process, usually to free memory. The regularly saved place survives. */
    private void pageLost() {
        if (web == null) return;
        navigation++;
        hideDetails();
        clearPlaybackOverlay();
        root.removeCallbacks(save);
        panel.removeCallbacks(poll);
        poster.removeCallbacks(checkFrame);
        closePage();
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setMessage("Страница закрыта системой. Возможно, не хватило памяти.")
                .setPositiveButton("Повторить", (dialog, button) -> recreate())
                .setNegativeButton("Назад", (dialog, button) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show().getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    @Override protected void onDestroy() {
        if (web != null) closePage();
        super.onDestroy();
    }
}
