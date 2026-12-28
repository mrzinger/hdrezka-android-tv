package tv.rezka.client;

import android.app.Activity;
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
        root.post(() -> move(0, 0, true));
        String script = Site.script(this, "player");
        web.setWebViewClient(new Site.Client(host) {
            @Override public void onPageFinished(WebView view, String link) {
                super.onPageFinished(view, link);
                if (host.equals(Site.origin(link))) view.evaluateJavascript(script, null);
            }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request.isForMainFrame())
                    Toast.makeText(PlayerActivity.this, "Не удалось открыть видео", Toast.LENGTH_LONG).show();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View view, CustomViewCallback callback) {
                if (fullscreen != null) { callback.onCustomViewHidden(); return; }
                fullscreen = view;
                close = callback;
                root.addView(view, -1, -1);
                cursor.bringToFront();
                move(0, 0, true);
            }
            @Override public void onHideCustomView() { exitFullscreen(); }
        });
        web.loadUrl(url);
        Toast.makeText(this, "Стрелки — курсор     OK — нажать     Назад — выход", Toast.LENGTH_LONG).show();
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
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        if (web != null) {
            web.evaluateJavascript("document.querySelectorAll('video,audio').forEach(v=>v.pause())", null);
            web.onPause();
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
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
