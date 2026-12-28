package tv.rezka.client;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.ProgressBar;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;

final class AppUpdater {
    private final Activity activity;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private Release pending;
    private boolean busy, manual;
    private volatile boolean closed;

    AppUpdater(Activity activity) {
        this.activity = activity;
    }

    private void post(Runnable action) {
        activity.runOnUiThread(() -> {
            if (!closed && !activity.isFinishing()) action.run();
        });
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    void check(boolean requested) {
        if (busy) {
            manual |= requested;
            return;
        }
        busy = true;
        manual = requested;
        if (requested) toast("Проверка обновлений…");
        worker.execute(() -> {
            try {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                fetch(Release.BASE + "latest/download/update.json", data, 16384, null);
                Release release = new Release(data.toString("UTF-8"));
                post(() -> {
                    busy = false;
                    if (release.code <= BuildConfig.VERSION_CODE) {
                        if (manual) toast("Установлена последняя версия");
                    } else if (BuildConfig.DEBUG) {
                        toast("Для обновлений установите подписанную версию из GitHub Releases");
                    } else if (activity.hasWindowFocus() || manual) {
                        offer(release);
                    }
                });
            } catch (Exception e) {
                post(() -> {
                    busy = false;
                    Diagnostics.add("Обновления · " + e.getClass().getSimpleName());
                    if (manual) toast("Не удалось проверить обновления на GitHub");
                });
            }
        });
    }

    private void offer(Release release) {
        dialog = new AlertDialog.Builder(activity)
                .setTitle("Доступно обновление " + release.version)
                .setMessage("Текущая версия " + BuildConfig.VERSION_NAME + ". Скачать обновление с GitHub?")
                .setNegativeButton("Позже", null)
                .setPositiveButton("Обновить", (d, which) -> {
                    if (activity.getPackageManager().canRequestPackageInstalls()) {
                        download(release);
                        return;
                    }
                    try {
                        pending = release;
                        activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + activity.getPackageName())));
                    } catch (RuntimeException e) {
                        pending = null;
                        toast("Разрешите установку из неизвестных источников для Rezka TV в настройках");
                    }
                }).show();
    }

    void resume() {
        if (pending == null) return;
        Release release = pending;
        pending = null;
        if (activity.getPackageManager().canRequestPackageInstalls()) download(release);
        else toast("Нет разрешения на установку приложений");
    }

    private void download(Release release) {
        busy = true;
        ProgressBar progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        dialog = new AlertDialog.Builder(activity).setTitle("Загрузка " + release.version)
                .setView(progress).setCancelable(false)
                .setNegativeButton("Отмена", (d, w) -> progress.setEnabled(false)).show();
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        dialog.setOnDismissListener(d -> cancelled.set(true));
        worker.execute(() -> {
            File dir = new File(activity.getCacheDir(), "updates");
            File apk = new File(dir, "RezkaTV.apk");
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (OutputStream out = new java.security.DigestOutputStream(new FileOutputStream(apk), digest)) {
                    fetch(release.url(), out, release.size, percent -> {
                        if (cancelled.get()) throw new InterruptedIOException();
                        post(() -> progress.setProgress(percent));
                    });
                }
                String hash = String.format(java.util.Locale.ROOT, "%064x", new java.math.BigInteger(1, digest.digest()));
                if (apk.length() != release.size || !hash.equals(release.hash) || !verify(apk, release))
                    throw new SecurityException("Invalid APK");
                post(() -> {
                    busy = false;
                    if (cancelled.get()) return;
                    dialog.dismiss();
                    try {
                        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", apk);
                        activity.startActivity(new Intent(Intent.ACTION_VIEW)
                                .setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                    } catch (RuntimeException e) {
                        toast("Не удалось открыть установщик Android");
                    }
                });
            } catch (Exception e) {
                apk.delete();
                post(() -> {
                    busy = false;
                    if (cancelled.get()) return;
                    dialog.dismiss();
                    Diagnostics.add("Загрузка обновления · " + e.getClass().getSimpleName());
                    toast("Не удалось загрузить или проверить обновление");
                });
            }
        });
    }

    @SuppressWarnings("deprecation")
    private boolean verify(File apk, Release release) throws PackageManager.NameNotFoundException {
        PackageManager pm = activity.getPackageManager();
        boolean modern = Build.VERSION.SDK_INT >= 28;
        int flags = modern ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(activity.getPackageName(), flags);
        PackageInfo candidate = pm.getPackageArchiveInfo(apk.getPath(), flags);
        if (candidate == null) return false;
        android.content.pm.Signature[] ours = modern ? installed.signingInfo.getApkContentsSigners() : installed.signatures;
        android.content.pm.Signature[] theirs = modern ? candidate.signingInfo.getApkContentsSigners() : candidate.signatures;
        return release.matches(candidate.packageName, modern ? candidate.getLongVersionCode() : candidate.versionCode,
                candidate.versionName, ours != null && ours.length == 1 && Arrays.equals(ours, theirs));
    }

    private interface Progress { void update(int percent) throws IOException; }

    private void fetch(String url, OutputStream out, long limit, Progress progress) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setUseCaches(false);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("HTTP error");
            try (InputStream in = connection.getInputStream()) {
                byte[] buffer = new byte[16384];
                long total = 0;
                int previous = -1;
                for (int n; (n = in.read(buffer)) != -1;) {
                    total += n;
                    if (closed || total > limit) throw new IOException();
                    out.write(buffer, 0, n);
                    int percent = (int) (100 * total / limit);
                    if (progress != null && percent != previous) progress.update(percent);
                    previous = percent;
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
        if (dialog != null) dialog.dismiss();
    }
}
