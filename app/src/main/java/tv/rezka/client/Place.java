package tv.rezka.client;

import org.json.JSONArray;
import org.json.JSONObject;

/** A catalog page and the poster to return to on it. */
final class Place {
    final String url;
    private String href = "";
    private int position, top, last;

    Place(String url) { this.url = url; }

    /**
     * Records a poster the viewer moved to. The toolbar can only be reached by going up through
     * the first row, so moves straight up keep the poster where the climb began.
     */
    void moved(int selected, int offset, int columns, JSONArray items) {
        int climbed = last - selected;
        last = selected;
        if (climbed <= 0 || climbed % columns != 0) keep(selected, offset, items);
    }

    /** Records a poster the viewer opened, however they reached it. */
    void keep(int selected, int offset, JSONArray items) {
        JSONObject item = items.optJSONObject(selected);
        if (item == null) return;
        last = position = selected;
        top = offset;
        href = item.optString("href");
    }

    int top() { return top; }

    /** Finds the same title after a reload, or the nearest position if the title is gone. */
    int find(JSONArray items) {
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null && !href.isEmpty() && href.equals(item.optString("href"))) return i;
        }
        return Math.max(0, Math.min(position, items.length() - 1));
    }
}
