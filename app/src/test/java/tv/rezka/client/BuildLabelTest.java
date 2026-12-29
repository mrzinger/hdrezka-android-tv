package tv.rezka.client;

import org.junit.Test;
import static org.junit.Assert.*;

public class BuildLabelTest {
    @Test public void showsSourceIdAndMarksDebugBuilds() {
        assertTrue(BuildConfig.SOURCE_ID.matches("[0-9a-f]{8}"));
        assertEquals(BuildConfig.VERSION_NAME + " · " + BuildConfig.SOURCE_ID
                + ("debug".equals(BuildConfig.BUILD_TYPE) ? " debug" : ""), BuildLabel.text());
    }
}
