package tv.rezka.client;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.URI;
import java.util.regex.*;
import org.json.*;

/** Where the viewer stopped in one title. Audio, season and episode hold the keys player.js gives options. */
final class Progress {
    private static final int LIMIT = 500;
    private static final Pattern TITLE = Pattern.compile("(/[^/]+/[^/]+/\\d+-[^/]+?)(?:/.*)?(?:\\.html)?");
    final String audio, season, episode;
    /** Seconds. */
    final double position, duration;

    Progress(String audio, String season, String episode, double position, double duration) {
        this.audio = audio;
        this.season = season;
        this.episode = episode;
        this.position = position;
        this.duration = duration;
    }

    /** A title's path without the audio track or episode that some links add, so that all of them share an entry. */
    static String key(String url) {
        if (Site.origin(url).isEmpty()) return "";
        URI uri = URI.create(url);
        String path = uri.getRawPath();
        Matcher title = TITLE.matcher(path);
        if (title.matches()) return title.group(1);
        return uri.getRawQuery() == null ? path : path + "?" + uri.getRawQuery();
    }

    static Progress parse(String saved) {
        try {
            JSONObject item = new JSONObject(saved);
            return new Progress(item.optString("audio"), item.optString("season"), item.optString("episode"),
                    Math.max(0, item.optDouble("position", 0)), Math.max(0, item.optDouble("duration", 0)));
        } catch (JSONException unreadable) { return null; }
    }

    String json(long time) {
        try {
            return new JSONObject().put("audio", audio).put("season", season).put("episode", episode)
                    .put("position", position).put("duration", duration).put("time", time).toString();
        } catch (JSONException e) { throw new IllegalStateException(e); }
    }

    boolean sameVideo(Progress other) {
        return other != null && season.equals(other.season) && episode.equals(other.episode);
    }

    Progress withAudio(String name) { return new Progress(name, season, episode, position, duration); }

    /** Where to start, in milliseconds. A video watched to its credits starts over. */
    long resumeAt() {
        boolean finished = duration > 0 && duration - position <= Math.min(60, duration * 0.05);
        return finished ? 0 : (long) (position * 1000);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("progress", Context.MODE_PRIVATE);
    }

    static Progress load(Context context, String url) {
        return parse(prefs(context).getString(key(url), ""));
    }

    void save(Context context, String url) {
        String key = key(url);
        if (key.isEmpty()) return;
        SharedPreferences prefs = prefs(context);
        SharedPreferences.Editor editor = prefs.edit();
        if (!prefs.contains(key) && prefs.getAll().size() >= LIMIT) {
            String oldest = null;
            long earliest = Long.MAX_VALUE;
            for (String name : prefs.getAll().keySet()) {
                long time = 0;
                try {
                    time = new JSONObject(prefs.getString(name, "")).optLong("time");
                } catch (JSONException unreadable) { /* Remove it first. */ }
                if (time < earliest) {
                    earliest = time;
                    oldest = name;
                }
            }
            editor.remove(oldest);
        }
        editor.putString(key, json(System.currentTimeMillis())).apply();
    }
}
