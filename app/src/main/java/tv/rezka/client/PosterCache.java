package tv.rezka.client;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

final class PosterCache {
    static final int MAX_ENTRY = 2 * 1024 * 1024;
    private final File directory;
    private final long limit;

    PosterCache(File directory, long limit) {
        this.directory = directory;
        this.limit = limit;
    }

    static long lifetime(String control) {
        long ttl = TimeUnit.DAYS.toMillis(7);
        if (control == null) return ttl;
        for (String directive : control.split(",")) {
            String[] parts = directive.trim().split("=", 2);
            String name = parts[0].trim();
            if (name.equalsIgnoreCase("no-store") || name.equalsIgnoreCase("no-cache")) return 0;
            if (name.equalsIgnoreCase("max-age")) {
                if (parts.length != 2) return 0;
                try {
                    long seconds = Long.parseLong(parts[1].trim().replace("\"", ""));
                    ttl = Math.min(ttl, TimeUnit.SECONDS.toMillis(Math.max(0, seconds)));
                } catch (NumberFormatException invalid) { return 0; }
            }
        }
        return ttl;
    }

    private File file(String url) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
            return new File(directory, Base64.getUrlEncoder().withoutPadding().encodeToString(digest));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    // Store expiration in the modification time so each poster needs only one file.
    static final class Entry<T> {
        final T value;
        final long expires;

        Entry(T value, long expires) {
            this.value = value;
            this.expires = expires;
        }
    }

    synchronized Entry<byte[]> get(String url, long now) {
        File entry = file(url);
        if (!entry.isFile()) return null;
        long expires = entry.lastModified();
        if (expires > now && entry.length() <= MAX_ENTRY) {
            try { return new Entry<>(Files.readAllBytes(entry.toPath()), expires); }
            catch (IOException ignored) {}
        }
        entry.delete();
        return null;
    }

    synchronized void put(String url, byte[] data, long expires) {
        if (data.length > Math.min(limit, MAX_ENTRY)) return;
        if (!directory.isDirectory() && !directory.mkdirs()) return;
        File temp = new File(directory, "pending");
        try {
            Files.write(temp.toPath(), data);
            if (!temp.setLastModified(expires) || !temp.renameTo(file(url))) return;
            File[] files = directory.listFiles();
            if (files == null) return;
            long total = 0;
            for (File entry : files) total += entry.length();
            if (total <= limit) return;
            Arrays.sort(files, Comparator.comparingLong(File::lastModified));
            for (File entry : files) {
                long size = entry.length();
                if (entry.delete()) total -= size;
                if (total <= limit) break;
            }
        } catch (IOException ignored) {
            // A full or unavailable cache must not prevent displaying the image.
        } finally { temp.delete(); }
    }
}
