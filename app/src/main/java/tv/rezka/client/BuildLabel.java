package tv.rezka.client;

final class BuildLabel {
    static String text() {
        return BuildConfig.VERSION_NAME + " · " + BuildConfig.SOURCE_ID
                + (BuildConfig.DEBUG ? " debug" : "");
    }
}
