package tv.rezka.client;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

final class VideoCache {
    static final long LIMIT = 1024L * 1024 * 1024;
    private static final int BLOCK = 2 * 1024 * 1024;
    private final File directory;
    private final long limit;
    private final int blockSize;
    private final Map<File, Long> sizes = new LinkedHashMap<>();
    private boolean loaded;
    private long used;

    VideoCache(File directory, long limit, int blockSize) {
        this.directory = directory;
        this.limit = limit;
        this.blockSize = blockSize;
    }

    VideoCache(File directory) { this(directory, LIMIT, BLOCK); }

    static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    static final class Part {
        final File file;
        final String version;
        final long start, end, expires;

        Part(File file) {
            String[] fields = file.getName().split("\\.");
            if (fields.length != 5) throw new IllegalArgumentException();
            this.file = file;
            version = fields[1];
            start = Long.parseLong(fields[2]);
            end = Long.parseLong(fields[3]);
            expires = Long.parseLong(fields[4]);
            if (start < 0 || end <= start || end - start > BLOCK) throw new IllegalArgumentException();
        }
    }

    private void load() {
        if (loaded) return;
        File[] files = directory.listFiles();
        if (files == null) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (File file : files) {
            try {
                if (new Part(file).expires <= System.currentTimeMillis()) file.delete();
            } catch (IllegalArgumentException invalid) { file.delete(); }
            if (file.exists()) {
                long size = file.length();
                sizes.put(file, size);
                used += size;
            }
        }
        loaded = true;
    }

    // One response can span many blocks. Never join different transfers without a strong ETag.
    synchronized List<Part> find(String key, long offset, long end) {
        load();
        List<Part> available = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (File file : sizes.keySet()) {
            if (!file.getName().startsWith(key + ".")) continue;
            try {
                Part part = new Part(file);
                if (part.expires > now && part.end > offset && part.start < end) available.add(part);
            } catch (IllegalArgumentException ignored) {}
        }
        available.sort(Comparator.comparingLong(p -> p.start));
        List<Part> result = new ArrayList<>();
        String version = null;
        for (Part part : available) {
            if (part.end <= offset || version != null && !version.equals(part.version)) continue;
            version = part.version;
            result.add(part);
            offset = part.end;
            if (offset >= end) break;
        }
        return result;
    }

    synchronized void invalidate(String key, String version) {
        String prefix = key + "." + version + ".";
        Iterator<Map.Entry<File, Long>> entries = sizes.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<File, Long> entry = entries.next();
            File file = entry.getKey();
            if (file.getName().startsWith(prefix) && (file.delete() || !file.exists())) {
                used -= entry.getValue();
                entries.remove();
            }
        }
    }

    synchronized DataInputStream open(Part part) throws IOException {
        DataInputStream stream = new DataInputStream(new FileInputStream(part.file));
        Long size = sizes.remove(part.file);
        if (size != null) sizes.put(part.file, size);
        part.file.setLastModified(System.currentTimeMillis());
        return stream;
    }

    @android.annotation.SuppressLint("UsableSpace")
    private synchronized void put(String prefix, long start, long expires, String metadata,
                                  byte[] bytes, int length) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException();
        load();
        File file = new File(directory, prefix + start + "." + (start + length) + "." + expires);
        if (file.exists()) return;
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        new DataOutputStream(header).writeUTF(metadata);
        long size = header.size() + length;
        // Keep a reserve without asking Android to reclaim other apps' caches.
        if (size > limit || directory.getUsableSpace() < size + 32L * 1024 * 1024) throw new IOException();
        Iterator<Map.Entry<File, Long>> oldest = sizes.entrySet().iterator();
        while (used + size > limit && oldest.hasNext()) {
            Map.Entry<File, Long> entry = oldest.next();
            if (entry.getKey().delete() || !entry.getKey().exists()) {
                used -= entry.getValue();
                oldest.remove();
            }
        }
        if (used + size > limit) throw new IOException();
        File pending = new File(directory, "pending");
        try {
            try (OutputStream out = new FileOutputStream(pending)) {
                header.writeTo(out);
                out.write(bytes, 0, length);
            }
            if (!pending.renameTo(file)) throw new IOException();
            Long old = sizes.put(file, size);
            used += size - (old == null ? 0 : old);
        } finally { pending.delete(); }
    }

    // Tee only the bytes WebView consumes. A seek or close never drains the rest of the movie.
    InputStream record(InputStream source, String key, String version, long start, long length,
                       long expires, String metadata) {
        String prefix = key + "." + version + ".";
        return new FilterInputStream(source) {
            private byte[] bytes = new byte[(int) Math.min(length, blockSize)];
            private long position = start;
            private int count;

            private void commit() {
                if (count == 0) return;
                try {
                    put(prefix, position, expires, metadata, bytes, count);
                    position += count;
                } catch (IOException | SecurityException unavailable) { bytes = null; }
                count = 0;
            }

            @Override public int read(byte[] b, int off, int len) throws IOException {
                int n = in.read(b, off, len);
                int copied = 0;
                while (bytes != null && copied < n) {
                    int take = Math.min(n - copied, bytes.length - count);
                    System.arraycopy(b, off + copied, bytes, count, take);
                    copied += take;
                    count += take;
                    if (count == bytes.length || position + count == start + length) commit();
                }
                return n;
            }

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
            }

            @Override public long skip(long n) { return 0; }

            @Override public void close() throws IOException {
                commit();
                super.close();
            }
        };
    }
}
