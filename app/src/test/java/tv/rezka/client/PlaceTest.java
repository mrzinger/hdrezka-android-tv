package tv.rezka.client;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlaceTest {
    private final Place place = new Place("https://example.com/");

    private JSONArray titles(int from, int to) throws Exception {
        JSONArray items = new JSONArray();
        for (int i = from; i < to; i++) items.put(new JSONObject().put("href", "https://example.com/" + i));
        return items;
    }

    @Test public void startsAtTheFirstPoster() throws Exception {
        assertEquals(0, place.find(titles(0, 36)));
        assertEquals(0, place.top());
    }

    @Test public void keepsTheLastSelectedPoster() throws Exception {
        JSONArray items = titles(0, 36);
        place.keep(17, 80, items);
        place.keep(12, 40, items);
        assertEquals(12, place.find(items));
        assertEquals(40, place.top());
    }

    @Test public void followsATitleThatShiftedOrFallsBackToItsPosition() throws Exception {
        place.keep(17, 80, titles(0, 36));
        assertEquals(15, place.find(titles(2, 38)));
        assertEquals(17, place.find(titles(100, 136)));
        assertEquals(9, place.find(titles(100, 110)));
    }
}
