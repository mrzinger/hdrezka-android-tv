package tv.rezka.client;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Process-local history. All changes to the timeline run on the UI thread. */
final class Diagnostics {
    private static final ArrayDeque<String> events = new ArrayDeque<>();
    private static final long start = SystemClock.elapsedRealtime();
    private static final Pattern NET_ERROR = Pattern.compile("ERR_[A-Z0-9_]{1,64}");
    private static final ExecutorService resolver = Executors.newSingleThreadExecutor();
    private static final int EVENTS = 60, DEBUG_EVENTS = 500;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static volatile boolean debugging;
    private static boolean resolving, rendering;
    private static WeakReference<TextView> output = new WeakReference<>(null);

    static String seconds(long millis) {
        return String.format(new java.util.Locale("ru"), "%.1f с", millis / 1000.0);
    }

    static String error(int code, CharSequence description) {
        Matcher m = NET_ERROR.matcher(description == null ? "" : description);
        String name = m.find() ? " " + m.group() : "";
        String reason = "";
        switch (code) {
            case -2: reason = " · DNS не нашёл адрес сайта"; break;
            case -6: reason = " · Нет соединения с сервером"; break;
            case -8: reason = " · Истекло время ожидания"; break;
            case -11: reason = " · Ошибка TLS"; break;
            default: break;
        }
        return "WebView (" + code + ")" + name + reason;
    }

    /** Whether the viewer turned on the debug mode. Any thread may ask. */
    static boolean debugging() { return debugging; }

    private static android.content.SharedPreferences settings(Context context) {
        return context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE);
    }

    static void load(Context context) { debugging = settings(context).getBoolean("debug", false); }

    private static void setDebugging(Context context, boolean on) {
        settings(context).edit().putBoolean("debug", on).apply();
        debugging = on;
        add("Режим отладки · " + (on ? "включён" : "выключен"));
    }

    /** Records a detail that only the debug mode shows. Any thread may call this. */
    static void debug(String event) {
        if (!debugging) return;
        if (Looper.myLooper() == Looper.getMainLooper()) add(event);
        else main.post(() -> add(event));
    }

    static void add(String event) {
        if (debugging) Log.d("RezkaTV", event);
        while (events.size() >= (debugging ? DEBUG_EVENTS : EVENTS)) events.removeLast();
        events.addFirst(String.format(Locale.ROOT, "+%.1f с   %s",
                (SystemClock.elapsedRealtime() - start) / 1000.0, event));
        // The debug mode can add many events at once.
        if (rendering || output.get() == null) return;
        rendering = true;
        main.post(() -> {
            rendering = false;
            render();
        });
    }

    private static void render() {
        TextView view = output.get();
        if (view != null) view.setText(String.join("\n", events));
    }

    private static void checkDns(String origin) {
        if (resolving) return;
        String host = URI.create(origin).getHost();
        resolving = true;
        add("DNS · Проверка " + host);
        resolver.execute(() -> {
            String result;
            try {
                int count = InetAddress.getAllByName(host).length;
                result = "найдено адресов: " + count;
            } catch (UnknownHostException | SecurityException e) {
                result = "адрес не найден";
            }
            String message = "DNS · " + host + " · " + result;
            main.post(() -> {
                resolving = false;
                add(message);
            });
        });
    }

    private static void labelDebugging(Button button) {
        button.setText(debugging ? R.string.debug_on : R.string.debug_off);
    }

    /** Runs the callback after the viewer turns the debug mode on or off. */
    static void show(Activity activity, String origin, Runnable changed) {
        PackageInfo web = WebView.getCurrentWebViewPackage();
        String version = web == null ? "?" : web.versionName;
        ScrollView scroll = new ScrollView(activity);
        TextView log = new TextView(activity);
        int inset = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        log.setPadding(inset, inset / 2, inset, inset / 2);
        log.setTextSize(15);
        log.setLineSpacing(0, 1.25f);
        scroll.addView(log);
        Button debug = new Button(activity, null, android.R.attr.buttonBarButtonStyle);
        debug.setFocusableInTouchMode(true);
        labelDebugging(debug);
        debug.setOnClickListener(v -> {
            setDebugging(activity, !debugging);
            labelDebugging(debug);
            changed.run();
        });
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams start = new LinearLayout.LayoutParams(-2, -2);
        start.leftMargin = inset / 2;
        body.addView(debug, start);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Диагностика · " + origin)
                .setMessage(android.text.TextUtils.concat("Rezka TV " + BuildLabel.text() + "  ·  Android "
                        + Build.VERSION.RELEASE + "  ·  WebView " + version + "\n",
                        Hint.of(activity, "↑ ↓ — прокрутка     ← → — выбор кнопки")))
                .setView(body)
                .setPositiveButton("Закрыть", null)
                .setNegativeButton("Проверить DNS", null)
                .setNeutralButton("Очистить", null)
                .create();
        dialog.setOnDismissListener(d -> { if (output.get() == log) output.clear(); });
        int[] actions = {AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE};
        dialog.setOnKeyListener((d, key, event) -> {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    View[] buttons = {debug, dialog.getButton(actions[0]), dialog.getButton(actions[1]),
                            dialog.getButton(actions[2])};
                    int selected = buttons.length - 1;
                    for (int i = 0; i < buttons.length; i++) {
                        if (buttons[i].hasFocus()) selected = i;
                    }
                    int step = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    buttons[(selected + step + buttons.length) % buttons.length].requestFocus();
                }
                return true;
            }
            if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN)
                scroll.smoothScrollBy(0, (key == KeyEvent.KEYCODE_DPAD_UP ? -3 : 3) * inset);
            return true;
        });
        output = new WeakReference<>(log);
        render();
        dialog.show();
        for (int action : actions) dialog.getButton(action).setFocusableInTouchMode(true);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> {
            scroll.scrollTo(0, 0);
            checkDns(origin);
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            events.clear();
            render();
        });
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }
}
