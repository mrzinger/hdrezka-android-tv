package tv.rezka.client;

import java.net.URI;
import java.util.*;
import java.util.function.*;

/**
 * Follows the files a title loads, for the debug panel and the log. Shows only a file's type and host,
 * because its address can carry access tokens. UI thread only.
 */
final class ResourceLoads {
    private static final int LIMIT = 200, WAITING = 4, DONE = 6;

    private static final class Row {
        String label, result;
        long since;
        boolean failed;
    }

    private final Map<Object, Row> rows = new LinkedHashMap<>();
    private final LongSupplier clock;
    private final Consumer<String> log;
    private int done, failed;

    ResourceLoads(LongSupplier clock, Consumer<String> log) {
        this.clock = clock;
        this.log = log;
    }

    /** Names the type and host of an address. The hint is used when the address has no known extension. */
    static String describe(String url, String hint) {
        String host = "", path = "";
        try {
            URI uri = URI.create(url);
            if (uri.getHost() != null) host = uri.getHost();
            if (uri.getPath() != null) path = uri.getPath().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException invalid) { /* Browsers accept addresses that Java does not. */ }
        String type;
        switch (path.substring(path.lastIndexOf('.') + 1)) {
            case "m3u8": case "mpd": type = "плейлист"; break;
            case "ts": case "m4s": case "cmfv": case "cmfa": type = "сегмент видео"; break;
            case "mp4": case "webm": case "m4v": type = "видеофайл"; break;
            case "m4a": case "aac": case "mp3": type = "звук"; break;
            case "vtt": case "srt": type = "субтитры"; break;
            case "js": type = "скрипт"; break;
            case "css": type = "стили"; break;
            case "woff": case "woff2": case "ttf": type = "шрифт"; break;
            case "jpg": case "jpeg": case "png": case "gif": case "webp": case "svg": case "ico": case "avif":
                type = "картинка"; break;
            default: type = hint;
        }
        return host.isEmpty() ? type : type + " · " + host;
    }

    /** Names a request by the way the page made it. */
    static String initiator(String name) {
        switch (name) {
            case "script": return "скрипт";
            case "img": case "image": return "картинка";
            case "css": case "link": return "стили";
            case "iframe": return "встроенная страница";
            case "video": case "audio": return "видеофайл";
            case "xmlhttprequest": case "fetch": case "beacon": return "запрос данных";
            default: return "файл";
        }
    }

    static String size(long bytes) {
        if (bytes < 1024) return bytes + " Б";
        if (bytes < 1024 * 1024) return bytes / 1024 + " КБ";
        return String.format(new Locale("ru"), "%.1f МБ", bytes / 1048576.0);
    }

    /** Forgets the previous video. */
    void clear() {
        rows.clear();
        done = failed = 0;
    }

    /** Forgets requests that a closed player will never report. */
    void dropWaiting() { rows.values().removeIf(row -> row.result == null); }

    private Row row(Object key, String label) {
        // Put the newest result last.
        Row row = rows.remove(key);
        if (row == null) {
            row = new Row();
            row.label = label;
            row.since = clock.getAsLong();
            if (rows.size() >= LIMIT) rows.remove(rows.keySet().iterator().next());
        }
        rows.put(key, row);
        return row;
    }

    void started(Object key, String label) {
        rows.remove(key);
        row(key, label);
        log.accept("→ " + label);
    }

    /** A size of zero means the site doesn't reveal it. */
    void finished(Object key, String label, long millis, long bytes) {
        Row row = row(key, label);
        // The page also reports the time of a request that failed.
        if (row.failed) return;
        row.label = label;
        row.result = millis + " мс" + (bytes > 0 ? " · " + size(bytes) : "");
        done++;
        log.accept("✓ " + row.label + " · " + row.result);
    }

    void failed(Object key, String label, String reason) {
        Row row = row(key, label);
        row.failed = true;
        row.result = reason;
        failed++;
        log.accept("✕ " + row.label + " · " + reason);
    }

    void cancelled(Object key, String label) {
        rows.remove(key);
        log.accept("– " + label + " · отменено");
    }

    /** Lists the requests that still wait for an answer, then the latest results. */
    String text() {
        List<String> waiting = new ArrayList<>(), results = new ArrayList<>();
        for (Row row : rows.values()) {
            if (row.result == null) waiting.add("→ " + row.label + " · "
                    + String.format(new Locale("ru"), "%.1f с", (clock.getAsLong() - row.since) / 1000.0));
            else results.add((row.failed ? "✕ " : "✓ ") + row.label + " · " + row.result);
        }
        StringBuilder text = new StringBuilder("Загружено: " + done + " · ожидают: " + waiting.size()
                + " · ошибок: " + failed);
        for (String line : waiting.subList(0, Math.min(WAITING, waiting.size()))) text.append('\n').append(line);
        Collections.reverse(results);
        for (String line : results.subList(0, Math.min(DONE, results.size()))) text.append('\n').append(line);
        return text.toString();
    }
}
