package tv.rezka.client;

import org.json.JSONArray;
import org.json.JSONObject;

/** A catalog page and the poster to return to on it. */
final class Place {
    final String url;
    private String href = "";
    private int position, top;

    Place(String url) { this.url = url; }

    /** Records the poster the viewer selected or opened. */
    void keep(int selected, int offset, JSONArray items) {
        JSONObject item = items.optJSONObject(selected);
        if (item == null) return;
        position = selected;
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
