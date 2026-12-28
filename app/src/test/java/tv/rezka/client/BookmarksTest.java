package tv.rezka.client;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BookmarksTest {
    private static final String SITE = "https://tv.example";

    private static JSONObject item(String href, String title) throws JSONException {
        return new JSONObject().put("href", href).put("title", title)
                .put("info", "2024").put("image", "https://images.example/cover.jpg");
    }

    @Test public void togglesAndSurvivesRestart() throws Exception {
        Bookmarks saved = new Bookmarks("[]");
        assertTrue(saved.toggle(item(SITE + "/films/1", "Первый")));
        assertTrue(saved.toggle(item(SITE + "/films/2", "Второй")));

        Bookmarks reopened = new Bookmarks(saved.toString());
        JSONArray list = reopened.list(SITE);
        assertEquals(2, list.length());
        assertEquals("newest first", "Второй", list.getJSONObject(0).getString("title"));
        assertEquals("https://images.example/cover.jpg", list.getJSONObject(1).getString("image"));

        assertFalse(reopened.toggle(item(SITE + "/films/1", "Первый")));
        assertFalse(reopened.contains(SITE + "/films/1"));
        assertTrue(reopened.contains(SITE + "/films/2"));
    }

    @Test public void followsTheConfiguredSite() throws Exception {
        Bookmarks saved = new Bookmarks("[]");
        saved.toggle(item(SITE + "/films/1?a=%D1%8F", "Фильм"));
        String moved = "https://mirror.example/films/1?a=%D1%8F";
        assertTrue(saved.contains(moved));
        assertEquals(moved, saved.list("https://mirror.example").getJSONObject(0).getString("href"));
        assertFalse(saved.toggle(item(moved, "Фильм")));
        assertEquals(0, saved.list(SITE).length());
    }

    @Test public void ignoresUnreadableDataAndUnsafeLinks() throws Exception {
        assertEquals(0, new Bookmarks("broken").list(SITE).length());
        assertEquals(0, new Bookmarks("[null, {}, {\"href\":\"http://tv.example/1\"}]").list(SITE).length());
        assertFalse(new Bookmarks("[]").toggle(item("javascript:void(0)", "x")));
    }
}
