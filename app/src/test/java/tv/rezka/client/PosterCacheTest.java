package tv.rezka.client;

import java.io.File;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PosterCacheTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private static final String URL = "https://example.test/cover?id=1";
    private static final byte[] DATA = {1, 2, 3};

    @Test public void survivesRestartAndSeparatesQueryStrings() throws Exception {
        File dir = folder.newFolder();
        new PosterCache(dir, 10).put(URL, DATA, 5000);
        PosterCache reopened = new PosterCache(dir, 10);
        assertArrayEquals(DATA, reopened.get(URL, 4000).value);
        assertNull(reopened.get(URL + "2", 4000));
        assertNull(reopened.get(URL, 5000));
        assertEquals(0, dir.list().length);
    }

    @Test public void evictsSoonestExpiryAndSkipsOversizedEntries() throws Exception {
        PosterCache cache = new PosterCache(folder.newFolder(), 5);
        cache.put(URL, DATA, 5000);
        cache.put(URL + "2", DATA, 9000);
        cache.put(URL + "3", new byte[6], 10000);
        assertNull(cache.get(URL, 1000));
        assertArrayEquals(DATA, cache.get(URL + "2", 1000).value);
        assertNull(cache.get(URL + "3", 1000));
    }

    @Test public void unavailableDirectoryIsACacheMiss() throws Exception {
        PosterCache cache = new PosterCache(folder.newFile(), 10);
        cache.put(URL, DATA, 5000);
        assertNull(cache.get(URL, 1000));
    }

    @Test public void honorsServerLimits() {
        assertEquals(0, PosterCache.lifetime("public, no-store"));
        assertEquals(0, PosterCache.lifetime("no-cache"));
        assertEquals(0, PosterCache.lifetime("max-age=0"));
        assertEquals(60000, PosterCache.lifetime("public, max-age=60"));
        assertTrue(PosterCache.lifetime(null) > 0);
        assertEquals(PosterCache.lifetime(null), PosterCache.lifetime("max-age=99999999"));
    }
}
