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
        Object key;
        String label, result;
        long since;
        boolean failed, reported;

        /** The app's own player numbers its requests. The page's are known by address. */
        boolean ownPlayer() { return !(key instanceof String); }

        boolean media() { return label.matches("(плейлист|сегмент видео|видеофайл|звук)( .*)?"); }
    }

    /** Every request has its own row, because a player can ask for parts of one file at the same time. */
    private final List<Row> rows = new ArrayList<>();
    private final LongSupplier clock;
    private final Consumer<String> log;
    private int done, failed, generation;
    private long clearedAt;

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

    /** Forgets the previous video, including results of its requests that arrive later. */
    void clear(long at) {
        rows.clear();
        done = failed = 0;
        clearedAt = at;
        generation++;
    }

    /** Changes with every clear, so that a page report requested before it can be dropped. */
    int generation() { return generation; }

    /** Forgets requests that a closed player will never report. */
    void dropOwnPlayer() { rows.removeIf(row -> row.result == null && row.ownPlayer()); }

    private Row add(Object key, String label, long since) {
        if (rows.size() >= LIMIT) {
            // A request that still waits matters more than an old result.
            Row oldest = rows.get(0);
            for (Row row : rows) {
                if (row.result == null) continue;
                oldest = row;
                break;
            }
            rows.remove(oldest);
        }
        Row row = new Row();
        row.key = key;
        row.label = label;
        row.since = since;
        rows.add(row);
        return row;
    }

    private Row waiting(Object key) {
        for (Row row : rows) if (row.result == null && row.key.equals(key)) return row;
        return null;
    }

    private void finish(Row row, String result) {
        row.result = result;
        // Keep the newest result last.
        rows.remove(row);
        rows.add(row);
    }

    void started(Object key, String label, long since) {
        if (since < clearedAt) return;
        add(key, label, since);
        log.accept("→ " + label);
    }

    /** A size of zero means the site doesn't reveal it. */
    void finished(Object key, String label, long since, long millis, long bytes) {
        Row match = null;
        for (Row row : rows) {
            // The page also reports the time of a request that failed.
            boolean open = row.result == null || (row.failed && !row.reported);
            // A request made after this one ended is another one. Allow for rounding.
            if (!open || !row.key.equals(key) || row.since > since + millis + 50) continue;
            if (match == null || Math.abs(row.since - since) < Math.abs(match.since - since)) match = row;
        }
        if (match == null) {
            if (since < clearedAt) return;
            match = add(key, label, since);
        }
        match.reported = true;
        if (match.failed) return;
        match.label = label;
        finish(match, millis + " мс" + (bytes > 0 ? " · " + size(bytes) : ""));
        done++;
        log.accept("✓ " + label + " · " + match.result);
    }

    void failed(Object key, String label, String reason) {
        Row row = waiting(key);
        if (row == null) row = add(key, label, clock.getAsLong());
        row.failed = true;
        finish(row, reason);
        failed++;
        log.accept("✕ " + row.label + " · " + reason);
    }

    void cancelled(Object key, String label) {
        rows.remove(waiting(key));
        log.accept("– " + label + " · отменено");
    }

    private String describe(Row row) {
        return "→ " + row.label + " · "
                + String.format(new Locale("ru"), "%.1f с", (clock.getAsLong() - row.since) / 1000.0);
    }

    /**
     * Lists waiting requests, then the latest results. Some page requests never report an end, so the own
     * player's requests come first, then the page's newest media requests, then its other newest ones.
     */
    String text() {
        List<String> own = new ArrayList<>(), media = new ArrayList<>(), other = new ArrayList<>(),
                results = new ArrayList<>();
        for (Row row : rows) {
            if (row.result != null) results.add(0, (row.failed ? "✕ " : "✓ ") + row.label + " · " + row.result);
            else if (row.ownPlayer()) own.add(describe(row));
            else (row.media() ? media : other).add(0, describe(row));
        }
        own.addAll(media);
        own.addAll(other);
        StringBuilder text = new StringBuilder("Загружено: " + done + " · ожидают: " + own.size()
                + " · ошибок: " + failed);
        for (String line : own.subList(0, Math.min(WAITING, own.size()))) text.append('\n').append(line);
        for (String line : results.subList(0, Math.min(DONE, results.size()))) text.append('\n').append(line);
        return text.toString();
    }
}
