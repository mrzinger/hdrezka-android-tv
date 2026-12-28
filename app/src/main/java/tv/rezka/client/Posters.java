package tv.rezka.client;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.Executor;
import tv.rezka.client.PosterCache.Entry;

final class Posters {
    private static final LruCache<String, Entry<Bitmap>> images =
            new LruCache<String, Entry<Bitmap>>(24 * 1024 * 1024) {
                @Override protected int sizeOf(String key, Entry<Bitmap> entry) {
                    return entry.value.getByteCount();
                }
            };
    private static PosterCache disk;
    private static final Object[] locks = new Object[64];
    static {
        for (int i = 0; i < locks.length; i++) locks[i] = new Object();
    }

    private static synchronized PosterCache disk(Context context) {
        if (disk == null) disk = new PosterCache(new File(context.getCacheDir(), "posters"), 64L * 1024 * 1024);
        return disk;
    }

    private static Bitmap cached(String url) {
        Entry<Bitmap> entry = images.get(url);
        return entry != null && entry.expires > System.currentTimeMillis() ? entry.value : null;
    }

    static void load(String url, ImageView poster, Executor downloads) {
        if (url == null || url.isEmpty()) return;
        Bitmap cached = cached(url);
        if (cached != null) poster.setImageBitmap(cached);
        else if (!Site.origin(url).isEmpty()) {
            Context context = poster.getContext().getApplicationContext();
            downloads.execute(() -> {
                // Recheck after waiting for another card or the title screen to finish this URL.
                Bitmap bitmap;
                synchronized (locks[url.hashCode() & (locks.length - 1)]) {
                    bitmap = fetch(url, context);
                }
                if (bitmap != null) poster.post(() -> poster.setImageBitmap(bitmap));
            });
        }
    }

    private static Bitmap fetch(String url, Context context) {
        Bitmap cached = cached(url);
        if (cached != null) return cached;
        PosterCache cache = disk(context);
        Entry<byte[]> entry = cache.get(url, System.currentTimeMillis());
        HttpURLConnection conn = null;
        try {
            if (entry != null) {
                Bitmap bitmap = decode(new ByteArrayInputStream(entry.value));
                if (bitmap != null) {
                    images.put(url, new Entry<>(bitmap, entry.expires));
                    return bitmap;
                }
            }
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            long ttl = PosterCache.lifetime(conn.getHeaderField("Cache-Control"));
            long expires = System.currentTimeMillis() + ttl;
            try (BufferedInputStream stream = new BufferedInputStream(conn.getInputStream())) {
                if (ttl == 0) return decode(stream);
                byte[] data = readSmallImage(stream, conn.getContentLength());
                Bitmap bitmap = decode(data == null ? stream : new ByteArrayInputStream(data));
                if (bitmap != null) {
                    images.put(url, new Entry<>(bitmap, expires));
                    if (data != null) cache.put(url, data, expires);
                }
                return bitmap;
            }
        } catch (IOException ignored) {
            return null;
        } finally { if (conn != null) conn.disconnect(); }
    }

    private static byte[] readSmallImage(BufferedInputStream stream, int length) throws IOException {
        if (length > PosterCache.MAX_ENTRY) return null;
        stream.mark(PosterCache.MAX_ENTRY + 1);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        while (data.size() < PosterCache.MAX_ENTRY + 1) {
            int n = stream.read(buffer, 0, Math.min(buffer.length, PosterCache.MAX_ENTRY + 1 - data.size()));
            if (n == -1) return data.toByteArray();
            data.write(buffer, 0, n);
        }
        stream.reset();
        return null;
    }

    private static Bitmap decode(InputStream stream) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        stream.mark(512 * 1024);
        BitmapFactory.decodeStream(stream, null, options);
        if (options.outWidth <= 0 || options.outHeight <= 0) return null;
        stream.reset();
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 960)
            options.inSampleSize *= 2;
        return BitmapFactory.decodeStream(stream, null, options);
    }
}
