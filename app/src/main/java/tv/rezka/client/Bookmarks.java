package tv.rezka.client;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.*;

/** Saved titles, keyed by path so that they survive a change of site address. */
final class Bookmarks {
    private final Map<String, JSONObject> items = new LinkedHashMap<>();

    Bookmarks(String saved) {
        try {
            JSONArray list = new JSONArray(saved);
            for (int i = 0; i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                String path = item == null ? "" : path(item.optString("href"));
                if (!path.isEmpty()) items.put(path, item);
            }
        } catch (JSONException ignored) { /* Start empty if the saved list is unreadable. */ }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("bookmarks", Context.MODE_PRIVATE);
    }

    static Bookmarks load(Context context) {
        return new Bookmarks(prefs(context).getString("items", "[]"));
    }

    void save(Context context) {
        prefs(context).edit().putString("items", toString()).apply();
    }

    private static String path(String url) {
        if (Site.origin(url).isEmpty()) return "";
        URI uri = URI.create(url);
        return uri.getRawPath() + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery());
    }

    boolean contains(String url) { return items.containsKey(path(url)); }

    /** Adds or removes a title and returns whether it is now saved. */
    boolean toggle(JSONObject item) {
        String path = path(item.optString("href"));
        if (path.isEmpty() || items.remove(path) != null) return false;
        items.put(path, item);
        return true;
    }

    /** Newest first, with links pointing at the given site. */
    JSONArray list(String host) {
        ArrayList<JSONObject> list = new ArrayList<>();
        try {
            for (Map.Entry<String, JSONObject> entry : items.entrySet())
                list.add(0, new JSONObject(entry.getValue().toString()).put("href", host + entry.getKey()));
        } catch (JSONException e) { throw new IllegalStateException(e); }
        return new JSONArray(list);
    }

    @Override public String toString() { return new JSONArray(items.values()).toString(); }
}
