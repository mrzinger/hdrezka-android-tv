package tv.rezka.client;

import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class VideoRequests {
    private static VideoCache disk;
    private static final Pattern MEDIA = Pattern.compile(".*\\.(mp4|webm|m4v|m4s|ts|m4a|aac|cmfv|cmfa)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE = Pattern.compile("bytes=(\\d+)-(\\d*)", Pattern.CASE_INSENSITIVE);

    private static synchronized VideoCache cache(File directory) {
        if (disk == null) disk = new VideoCache(new File(directory, "video"));
        return disk;
    }

    static WebResourceResponse intercept(File directory, String host, WebResourceRequest request) {
        if (request.isForMainFrame() || !"GET".equals(request.getMethod())) return null;
        String url = request.getUrl().toString();
        try {
            if (!eligible(url) || CookieManager.getInstance().getCookie(url) != null) return null;
            Response response = new VideoRequests(cache(directory), host, url, request.getRequestHeaders(),
                    () -> (HttpURLConnection) new URL(url).openConnection()).get();
            if (response == null) return null;
            return new WebResourceResponse(response.headers.get("Content-Type"), null,
                    response.status, response.status == 206 ? "Partial Content" : "OK",
                    response.headers, response.webViewBody());
        } catch (IOException | JSONException | RuntimeException unavailable) {
            return null;
        }
    }

    static boolean eligible(String url) {
        URI uri = URI.create(url);
        return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getPort() == -1 &&
                uri.getRawUserInfo() == null && MEDIA.matcher(uri.getPath()).matches();
    }

    interface Connection { HttpURLConnection open() throws IOException; }

    static final class Response {
        final int status;
        final Map<String, String> headers;
        final InputStream body;

        Response(int status, Map<String, String> headers, InputStream body) {
            this.status = status;
            this.headers = headers;
            this.body = body;
        }

        InputStream webViewBody() {
            if (status != 206) return body;
            String range = headers.get("Content-Range");
            long first = Long.parseLong(range.substring(6, range.indexOf('-')));
            long total = Long.parseLong(range.substring(range.indexOf('/') + 1));
            // Some WebViews seek to the absolute Range offset even for a 206 body.
            // Acknowledge that initial seek without discarding already-ranged bytes.
            return new FilterInputStream(body) {
                private long prefix = first;
                @Override public int available() { return (int) Math.min(Integer.MAX_VALUE, total); }
                @Override public long skip(long n) throws IOException {
                    if (prefix == 0) return super.skip(n);
                    long skipped = Math.min(prefix, Math.max(0, n));
                    prefix -= skipped;
                    return skipped;
                }
            };
        }
    }

    private final VideoCache cache;
    private final Connection connection;
    private final Map<String, String> headers = new TreeMap<>();
    private final String key, range;
    private long start, end = Long.MAX_VALUE; // Exclusive end.

    VideoRequests(VideoCache cache, String host, String url, Map<String, String> request, Connection connection) {
        this.cache = cache;
        this.connection = connection;
        for (Map.Entry<String, String> entry : request.entrySet())
            headers.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
        range = headers.remove("range");
        key = VideoCache.hash(host + "\n" + url + "\n" + new JSONObject(headers));
    }

    Response get() throws IOException, JSONException {
        for (String name : headers.keySet()) {
            if (!name.matches("accept|accept-language|accept-encoding|user-agent|origin|referer|sec-fetch-.*|sec-ch-.*"))
                return null;
        }
        if (range != null) {
            Matcher match = RANGE.matcher(range);
            if (!match.matches()) return null;
            start = Long.parseLong(match.group(1));
            if (!match.group(2).isEmpty()) end = Math.addExact(Long.parseLong(match.group(2)), 1);
            if (end <= start) return null;
        }
        List<VideoCache.Part> parts = cache.find(key, start, end);
        if (!parts.isEmpty()) {
            try {
                Response hit = cached(parts);
                if (hit != null) return hit;
            } catch (IOException | JSONException invalid) { /* Refetch missing or damaged entries. */ }
        }
        return fetch(start, end, null, 0);
    }

    private Response cached(List<VideoCache.Part> parts) throws IOException, JSONException {
        JSONObject meta;
        try (DataInputStream input = cache.open(parts.get(0))) {
            meta = new JSONObject(input.readUTF());
        }
        long total = meta.getLong("size");
        long stop = Math.min(end, total);
        String tag = meta.optString("ETag");
        if (!strong(tag)) {
            long next = start;
            for (VideoCache.Part part : parts) {
                if (part.start > next) return null;
                next = part.end;
            }
            if (next < stop) return null;
        }
        meta.remove("size");
        Map<String, String> out = new HashMap<>();
        for (Iterator<String> it = meta.keys(); it.hasNext();) {
            String name = it.next();
            out.put(name, meta.getString(name));
        }
        out.put("Content-Length", Long.toString(stop - start));
        if (range != null) out.put("Content-Range", "bytes " + start + "-" + (stop - 1) + "/" + total);
        // Validate an initial gap before handing the response to WebView so a changed
        // resource can fall back to the original request.
        VideoCache.Part first = parts.get(0);
        Response initial = null;
        if (first.start > start) {
            initial = fetch(start, first.start, tag, total);
            if (initial == null) {
                cache.invalidate(key, first.version);
                return null;
            }
        }
        Response prefix = initial;
        InputStream body = new InputStream() {
            private int index;
            private long offset = start, until = first.start;
            private InputStream current = prefix == null ? null : prefix.body;

            @Override public int read(byte[] b, int off, int len) throws IOException {
                if (offset >= stop) return -1;
                if (offset >= until) {
                    if (current != null) current.close();
                    if (index < parts.size() && parts.get(index).start <= offset) {
                        VideoCache.Part part = parts.get(index++);
                        DataInputStream input = cache.open(part);
                        current = input;
                        input.readUTF();
                        if (input.skip(offset - part.start) != offset - part.start) throw new EOFException();
                        until = Math.min(stop, part.end);
                    } else {
                        // Stop at the next cached block, even after a jump backwards.
                        until = index < parts.size() ? parts.get(index).start : stop;
                        Response tail = fetch(offset, until, tag, total);
                        if (tail == null) {
                            cache.invalidate(key, first.version);
                            throw new IOException("Video changed");
                        }
                        current = tail.body;
                    }
                }
                int read = current.read(b, off, (int) Math.min(len, until - offset));
                if (read < 0) throw new EOFException();
                offset += read;
                return read;
            }

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
            }

            @Override public void close() throws IOException {
                if (current != null) current.close();
            }
        };
        return new Response(range == null ? 200 : 206, out, body);
    }

    private static boolean strong(String tag) {
        return tag != null && tag.matches("\"[^\"\\r\\n]*\"");
    }

    private Response fetch(long offset, long limit, String validator, long expectedSize) throws IOException {
        HttpURLConnection conn = connection.open();
        boolean handedOff = false;
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(15000);
            for (Map.Entry<String, String> header : headers.entrySet())
                conn.setRequestProperty(header.getKey(), header.getValue());
            conn.setRequestProperty("Accept-Encoding", "identity");
            if (validator != null) {
                conn.setRequestProperty("Range", "bytes=" + offset + "-" + (limit == expectedSize ? "" : limit - 1));
                conn.setRequestProperty("If-Range", validator);
            } else if (range != null) conn.setRequestProperty("Range", range);
            int status = conn.getResponseCode();
            if (status != (range == null && validator == null ? 200 : 206)) return null;
            String mime = conn.getContentType();
            if (mime == null || !mime.toLowerCase(Locale.ROOT).matches("(video/(mp4|webm|mp2t|iso.segment|x-m4v)|audio/(aac|mp4|webm)|application/(octet-stream|mp4))") ||
                    conn.getContentEncoding() != null || conn.getHeaderField("Set-Cookie") != null) return null;
            long length = conn.getContentLengthLong();
            long total = length;
            if (status == 206) {
                String contentRange = conn.getHeaderField("Content-Range");
                if (length <= 0 || contentRange == null) return null;
                try { total = Long.parseLong(contentRange.substring(contentRange.lastIndexOf('/') + 1)); }
                catch (NumberFormatException malformed) { return null; }
                long stop = Math.min(total, limit);
                if (length != stop - offset ||
                        !contentRange.equals("bytes " + offset + "-" + (stop - 1) + "/" + total)) return null;
            }
            String tag = conn.getHeaderField("ETag");
            if (validator != null && (!validator.equals(tag) || total != expectedSize)) return null;
            Map<String, String> out = new HashMap<>();
            for (String name : new String[]{"Content-Type", "Accept-Ranges", "ETag", "Last-Modified",
                    "Access-Control-Allow-Origin", "Access-Control-Expose-Headers", "Access-Control-Allow-Credentials",
                    "Cross-Origin-Resource-Policy", "X-Content-Type-Options", "Content-Security-Policy",
                    "Content-Disposition", "Cache-Control", "Vary"}) {
                String value = conn.getHeaderField(name);
                if (value != null) out.put(name, value);
            }
            long now = System.currentTimeMillis();
            long expires = expiry(conn, now);
            InputStream body = new FilterInputStream(conn.getInputStream()) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { conn.disconnect(); }
                }
            };
            if (expires > now && length > 0) {
                String version = strong(tag) ? VideoCache.hash(tag + "/" + total) : UUID.randomUUID().toString();
                Map<String, String> meta = new HashMap<>(out);
                meta.put("size", Long.toString(total));
                body = cache.record(body, key, version, offset, length, expires, new JSONObject(meta).toString());
            }
            if (length >= 0) out.put("Content-Length", Long.toString(length));
            if (status == 206) out.put("Content-Range", conn.getHeaderField("Content-Range"));
            handedOff = true;
            return new Response(status, out, body);
        } finally { if (!handedOff) conn.disconnect(); }
    }

    static long expiry(HttpURLConnection conn, long now) {
        String control = "";
        for (Map.Entry<String, List<String>> field : conn.getHeaderFields().entrySet()) {
            if ("Cache-Control".equalsIgnoreCase(field.getKey()))
                control += "," + String.join(",", field.getValue());
            if ("Vary".equalsIgnoreCase(field.getKey()) && String.join(",", field.getValue()).contains("*"))
                return 0;
        }
        if (conn.getHeaderField("Pragma") != null) return 0;
        control = control.toLowerCase(Locale.ROOT);
        if (control.contains("private") || control.contains("no-store") || control.contains("no-cache")) return 0;
        Matcher age = Pattern.compile("(?:^|,)\\s*max-age\\s*=\\s*\"?(\\d+)\"?\\s*(?=,|$)").matcher(control);
        long date = conn.getHeaderFieldDate("Date", now);
        long lifetime;
        if (age.find()) {
            try { lifetime = Math.min(86400, Long.parseLong(age.group(1))) * 1000; }
            catch (NumberFormatException invalid) { return 0; }
            if (age.find()) return 0;
        } else {
            if (control.contains("max-age") || conn.getExpiration() <= date) return 0;
            lifetime = Math.min(86400000, conn.getExpiration() - date);
        }
        long elapsed = Math.max(now - date,
                1000L * conn.getHeaderFieldInt("Age", 0));
        return now + lifetime - Math.max(0, elapsed);
    }
}
