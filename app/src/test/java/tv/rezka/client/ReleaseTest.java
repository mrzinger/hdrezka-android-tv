package tv.rezka.client;

import org.json.JSONException;
import org.junit.Test;
import static org.junit.Assert.*;

public class ReleaseTest {
    private static final String HASH = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private Release release(int code, String version) throws JSONException {
        return new Release("{\"versionCode\":" + code + ",\"versionName\":\"" + version
                + "\",\"size\":123,\"sha256\":\"" + HASH + "\"}");
    }

    @Test public void acceptsOnlyMatchingSignedUpgrades() throws Exception {
        int next = BuildConfig.VERSION_CODE + 1;
        String id = BuildConfig.APPLICATION_ID;
        Release r = release(next, "2.0.0");
        assertEquals(Release.BASE + "download/v2.0.0/RezkaTV.apk", r.url());
        assertTrue(r.matches(id, next, "2.0.0", true));
        assertFalse(r.matches(id, next, "2.0.0", false));
        assertFalse(r.matches("other", next, "2.0.0", true));
        assertFalse(r.matches(id, next + 1, "2.0.0", true));
        assertFalse(r.matches(id, next, "2.0.1", true));
        assertFalse(release(next - 1, "2.0.0").matches(id, next - 1, "2.0.0", true));
    }

    @Test(expected = JSONException.class) public void rejectsPaths() throws Exception {
        release(10, "../other");
    }
}
