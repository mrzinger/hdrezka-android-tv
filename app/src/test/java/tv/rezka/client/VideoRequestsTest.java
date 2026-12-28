package tv.rezka.client;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.net.*;
import java.util.*;
import static org.junit.Assert.*;

public class VideoRequestsTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String SITE = "https://fixture.invalid";
    private static final String MOVIE = SITE + "/video.mp4?quality=1080";
    private final byte[] movie = new byte[64];
    private final List<String> requests = new ArrayList<>();
    private String control = "public, max-age=3600", etag = "\"v1\"";
    private VideoCache disk;

    @Before public void setup() {
        for (int i = 0; i < movie.length; i++) movie[i] = (byte) i;
        reopen();
    }

    private void reopen() { disk = new VideoCache(folder.getRoot(), 4096, 8); }

    private class Server extends HttpURLConnection {
        final Map<String, String> response = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        int first, last = movie.length - 1;

        Server() throws IOException { super(new URL(MOVIE)); }
        public void connect() {}
        public void disconnect() {}
        public boolean usingProxy() { return false; }
        public String getHeaderField(String name) { return response.get(name); }
        public Map<String, List<String>> getHeaderFields() {
            return control == null ? Collections.emptyMap() :
                    Collections.singletonMap("Cache-Control", Collections.singletonList(control));
        }
        public int getResponseCode() {
            String range = getRequestProperty("Range");
            requests.add(range);
            if (range != null) {
                String[] pair = range.substring(6).split("-");
                first = Integer.parseInt(pair[0]);
                if (pair.length == 2) last = Math.min(last, Integer.parseInt(pair[1]));
                response.put("Content-Range", "bytes " + first + "-" + last + "/" + movie.length);
            }
            response.put("Content-Type", "video/mp4");
            response.put("Content-Length", Integer.toString(last - first + 1));
            response.put("Cache-Control", control);
            response.put("ETag", etag);
            return range == null ? 200 : 206;
        }
        public InputStream getInputStream() { return new ByteArrayInputStream(movie, first, last - first + 1); }
    }

    private VideoRequests.Response request(String url, String range) throws Exception {
        Map<String, String> headers = new HashMap<>();
        if (range != null) headers.put("Range", range);
        return new VideoRequests(disk, SITE, url, headers, Server::new).get();
    }

    private void check(String url, String range, int first, int end) throws Exception {
        VideoRequests.Response response = request(url, range);
        assertEquals(range == null ? 200 : 206, response.status);
        assertEquals(Integer.toString(end - first), response.headers.get("Content-Length"));
        if (range != null) assertEquals("bytes " + first + "-" + (end - 1) + "/64",
                response.headers.get("Content-Range"));
        try (InputStream input = response.body) {
            assertArrayEquals(Arrays.copyOfRange(movie, first, end), input.readAllBytes());
        }
    }

    @Test public void rewindAndReopenFetchOnlyMissingBytes() throws Exception {
        try (InputStream input = request(MOVIE, "bytes=0-").body) {
            assertEquals(19, input.read(new byte[19]));
            check(MOVIE, "bytes=2-15", 2, 16);
        }
        reopen();
        check(MOVIE, "bytes=7-18", 7, 19);
        check(MOVIE, "bytes=11-", 11, 64);
        reopen();
        check(MOVIE, null, 0, 64);
        assertEquals(Arrays.asList("bytes=0-", "bytes=19-"), requests);
    }

    @Test public void qualitySwitchDoesNotRequestPreviousMinutes() throws Exception {
        check(MOVIE, null, 0, 64);
        check(MOVIE + "b", "bytes=40-", 40, 64);
        check(MOVIE + "b", "bytes=42-46", 42, 47);
        assertEquals(Arrays.asList(null, "bytes=40-"), requests);
    }

    @Test public void seekIntoGapOnlyFetchesMissingRanges() throws Exception {
        check(MOVIE, "bytes=32-", 32, 64);
        check(MOVIE, "bytes=8-15", 8, 16);
        check(MOVIE, "bytes=4-", 4, 64);
        reopen();
        check(MOVIE, "bytes=4-", 4, 64);
        assertEquals(Arrays.asList("bytes=32-", "bytes=8-15", "bytes=4-7", "bytes=16-31"), requests);
    }

    @Test public void webViewInitialSeekDoesNotSkipTheRangeTwice() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            try (InputStream stream = request(MOVIE, "bytes=40-").webViewBody()) {
                assertEquals(64, stream.available());
                assertEquals(40, stream.skip(40));
                assertArrayEquals(Arrays.copyOfRange(movie, 40, 64), stream.readAllBytes());
            }
        }
        assertEquals(1, requests.size());
    }

    @Test public void unvalidatedSegmentsCanBeReplayedButNotJoined() throws Exception {
        etag = null;
        check(MOVIE, "bytes=0-20", 0, 21);
        check(MOVIE, "bytes=0-20", 0, 21);
        check(MOVIE, "bytes=3-", 3, 64);
        assertEquals(Arrays.asList("bytes=0-20", "bytes=3-"), requests);
    }

    @Test public void changedVersionCannotBeSpliced() throws Exception {
        check(MOVIE, "bytes=0-15", 0, 16);
        etag = "\"v2\"";
        try (InputStream in = request(MOVIE, "bytes=8-").body) {
            assertThrows(IOException.class, in::readAllBytes);
        }
        check(MOVIE, "bytes=8-", 8, 64);
    }

    @Test public void cacheDirectivesAndFailures() throws Exception {
        for (String value : new String[]{null, "private, max-age=99", "no-store, max-age=60",
                "max-age=0", "no-cache, max-age=60"}) {
            control = value;
            check(MOVIE, null, 0, 64);
            assertEquals(0, folder.getRoot().list().length);
        }
        control = "max-age=60";
        disk = new VideoCache(folder.newFile(), 1024, 8);
        check(MOVIE, null, 0, 64);
    }

    @Test public void boundedStorageKeepsRecentBytes() throws Exception {
        disk = new VideoCache(folder.getRoot(), 430, 8);
        check(MOVIE, null, 0, 64);
        assertTrue(Arrays.stream(folder.getRoot().listFiles()).mapToLong(File::length).sum() <= 430);
        check(MOVIE, "bytes=56-", 56, 64);
        check(MOVIE, "bytes=0-7", 0, 8);
        assertEquals(Arrays.asList(null, "bytes=0-7"), requests);
    }

    @Test public void bypassNonMediaAndAuthenticatedRequests() throws Exception {
        assertTrue(VideoRequests.eligible(MOVIE));
        assertTrue(VideoRequests.eligible(SITE + "/part.ts"));
        assertFalse(VideoRequests.eligible(SITE + "/part.key"));
        assertFalse(VideoRequests.eligible(SITE + "/index.m3u8"));
        assertFalse(VideoRequests.eligible("http://fixture.invalid/video.mp4"));
        assertNull(request(MOVIE, "bytes=0-1,4-6"));
        assertNull(new VideoRequests(disk, SITE, MOVIE,
                Collections.singletonMap("Authorization", "test"), Server::new).get());
        assertTrue(requests.isEmpty());
    }
}
