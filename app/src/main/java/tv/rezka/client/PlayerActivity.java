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
    private WebView web;
    private FrameLayout root;
    private View cursor, fullscreen;
    private WebChromeClient.CustomViewCallback close;
    private float density;
    private final Runnable hide = () -> cursor.setVisibility(View.INVISIBLE);

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent().getStringExtra("url");
        String host = getIntent().getStringExtra("host");
        if (url == null || host == null || host.isEmpty() || !host.equals(Site.origin(url))) {
            finish();
            return;
        }
        density = getResources().getDisplayMetrics().density;
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);
        Diagnostics.add("Плеер · " + host);
        web = Site.browser(this);
        root.addView(web, -1, -1);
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
        String script = Site.script(this, "player");
        web.setWebViewClient(new Site.Client(host) {
            @Override public void onPageFinished(WebView view, String link) {
                super.onPageFinished(view, link);
                if (host.equals(Site.origin(link))) view.evaluateJavascript(script, ignored -> {
                    if (isDestroyed()) return;
                    if (pointer) web.evaluateJavascript("window.rezkaTV && window.rezkaTV('page')", null);
                    else refreshPanel();
                });
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame()) note.setText(Diagnostics.error(error.getErrorCode(), error.getDescription()));
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                fullscreen = view;
                close = callback;
                root.addView(view, -1, -1);
                cursor.bringToFront();
                if (pointer) move(0, 0, true);
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
        });
        web.loadDataWithBaseURL(url, "<html><head></head><body><h1>Title</h1><div id=\"cdnplayer\"><video></video></div><div id=\"translators-list\"><button class=\"b-translator__item\">Free track</button><button class=\"b-translator__item premium\">Paid track</button></div><ul id=\"simple-seasons-tabs\"><li>1</li></ul><div id=\"simple-episodes-tabs\"><ul class=\"b-simple_episodes__list active\"><li>1</li><li>2</li></ul></div></body></html>", "text/html", "UTF-8", url);

    }

    private final String[] groups = {"Озвучка", "Сезон", "Серия"};
    private final TextView[] choices = new TextView[3];
    private LinearLayout panel;
    private TextView play, note, original, position;
    private ProgressBar progress;
    private boolean pointer, ready, resumed;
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

    private TextView button(LinearLayout row, String name, Runnable action) {
        TextView t = text(name, 16);
        t.setFocusableInTouchMode(true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), 0, dp(13), 0);
        t.setOnClickListener(v -> action.run());
        View.OnFocusChangeListener highlight = (v, focus) -> {
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(8));
            background.setColor(focus ? 0xff57e4bd : 0xff273349);
            t.setBackground(background);
            t.setTextColor(focus ? 0xff101622 : Color.WHITE);
        };
        t.setOnFocusChangeListener(highlight);
        highlight.onFocusChange(t, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(46));
        lp.rightMargin = dp(8);
        row.addView(t, lp);
        return t;
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.BOTTOM);
        panel.setPadding(dp(36), 0, dp(36), dp(28));
        panel.setBackgroundColor(0xff101622);
        TextView title = text(getIntent().getStringExtra("title"), 27);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panel.addView(title, -1, dp(42));
        position = text("", 15);
        position.setVisibility(View.GONE);
        panel.addView(position, -1, dp(24));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff57e4bd));
        progress.setVisibility(View.GONE);
        panel.addView(progress, -1, dp(12));
        note = text("Загрузка плеера…", 15);
        note.setTextColor(0xffccd7e9);
        panel.addView(note, -1, dp(38));
        LinearLayout row = new LinearLayout(this);
        panel.addView(row, -1, -2);
        play = button(row, "▶ Смотреть", () -> control("play", 0));
        for (int i = 0; i < groups.length; i++) {
            final int group = i;
            choices[i] = button(row, groups[i], () -> choose(group));
            choices[i].setVisibility(View.GONE);
        }
        original = button(row, "Страница", () -> {
            pointer = true;
            panel.setVisibility(View.GONE);
            web.evaluateJavascript("window.rezkaTV && window.rezkaTV('page')", null);
            move(0, 0, true);
            Toast.makeText(this, "Стрелки — курсор     OK — нажать     Назад — меню", Toast.LENGTH_SHORT).show();
        });
        root.addView(panel, -1, -1);
        play.requestFocus();
    }

    private void showPanel() {
        pointer = false;
        cursor.setVisibility(View.INVISIBLE);
        panel.setVisibility(View.VISIBLE);
        panel.bringToFront();
        play.requestFocus();
        refreshPanel();
    }

    private String timestamp(int seconds) {
        return String.format(java.util.Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private void refreshPanel() {
        panel.removeCallbacks(poll);
        if (!resumed || panel.getVisibility() != View.VISIBLE) return;
        web.evaluateJavascript("window.rezkaTV && window.rezkaTV('status')", result -> {
            if (isDestroyed() || !resumed || panel.getVisibility() != View.VISIBLE) return;
            try {
                JSONObject state = new JSONObject(result);
                boolean found = state.getBoolean("ready");
                int duration = state.optInt("duration");
                int elapsed = state.optInt("position");
                progress.setVisibility(duration > 0 ? View.VISIBLE : View.GONE);
                position.setVisibility(progress.getVisibility());
                if (duration > 0) {
                    progress.setMax(duration);
                    progress.setProgress(elapsed);
                    position.setText(timestamp(elapsed) + "   /   " + timestamp(duration));
                }
                play.setText(state.optBoolean("playing") ? "К видео" :
                        elapsed > 0 && elapsed < duration ? "▶ Продолжить" : "▶ Смотреть");
                if (found != ready) {
                    ready = found;
                    if (ready) {
                        panel.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                                new int[]{0x22000000, 0x66000000, 0xff090e19}));
                        note.setText("OK — пауза    ← → — 10 секунд    ↓ — меню");
                        play.requestFocus();
                    } else panel.setBackgroundColor(0xff101622);
                }
                if (!ready) note.setText("Плеер не найден. Откройте «Страница» для проверки.");
                JSONArray counts = state.getJSONArray("groups");
                for (int i = 0; i < choices.length; i++) {
                    if (counts.optInt(i) == 0 && choices[i].hasFocus()) play.requestFocus();
                    choices[i].setVisibility(counts.optInt(i) > 0 ? View.VISIBLE : View.GONE);
                }
            } catch (JSONException ignored) {
                // Navigation can finish after the first poll.
            }
            panel.removeCallbacks(poll);
            panel.postDelayed(poll, 1800);
        });
    }

    private void choose(int group) {
        web.evaluateJavascript("window.rezkaTV('list'," + group + ")", result -> {
            if (isFinishing() || isDestroyed()) return;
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
                            web.evaluateJavascript("window.rezkaTV('pick'," + group + "," + index + ")", null);
                            note.setText(groups[group] + " · " + names[index]);
                            play.requestFocus();
                            panel.postDelayed(poll, 500);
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

    private void control(String command, int seconds) {
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        if (!ready) { original.requestFocus(); return; }
        panel.setVisibility(View.GONE);
        web.evaluateJavascript("window.rezkaTV('" + command + "'," + seconds + ")", result -> {
            if (isDestroyed() || pointer || "true".equals(result)) return;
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
            if (!watching && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if (down) {
                    View[] buttons = {play, choices[0], choices[1], choices[2], original};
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
                        case KeyEvent.KEYCODE_DPAD_DOWN:
                        case KeyEvent.KEYCODE_DPAD_UP:
                            if (down) showPanel();
                            return true;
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
                    Diagnostics.show(this, getIntent().getStringExtra("host"));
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
        else if (panel != null && panel.getVisibility() != View.VISIBLE) showPanel();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        resumed = false;
        if (web != null) {
            panel.removeCallbacks(poll);
            web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(v=>v.pause())", null);
            web.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        if (web != null) { web.onResume(); refreshPanel(); }
    }

    @Override protected void onDestroy() {
        if (web != null) {
            cursor.removeCallbacks(hide);
            exitFullscreen();
            root.removeView(web);
            web.destroy();
        }
        super.onDestroy();
    }
}
