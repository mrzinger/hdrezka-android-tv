package tv.rezka.client;

import org.json.JSONException;
import org.json.JSONObject;

final class Release {
    static final String BASE = "https://github.com/mrzinger/hdrezka-android-tv/releases/";
    final int code;
    final String version, hash;
    final long size;

    Release(String json) throws JSONException {
        JSONObject data = new JSONObject(json);
        code = data.getInt("versionCode");
        version = data.getString("versionName");
        hash = data.getString("sha256");
        size = data.getLong("size");
        if (code < 1 || !version.matches("[0-9]+[.][0-9]+[.][0-9]+")
                || !hash.matches("[0-9a-f]{64}") || size <= 0 || size > 100 * 1024 * 1024)
            throw new JSONException("Invalid release metadata");
    }

    String url() {
        return BASE + "download/v" + version + "/RezkaTV.apk";
    }

    boolean matches(String id, long apkCode, String name, boolean signedByUs) {
        return signedByUs && BuildConfig.APPLICATION_ID.equals(id) && code > BuildConfig.VERSION_CODE
                && code == apkCode && version.equals(name);
    }
}
