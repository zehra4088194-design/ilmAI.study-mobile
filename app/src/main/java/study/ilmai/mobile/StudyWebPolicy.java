package study.ilmai.mobile;

/** Fixed first-party launch origins; external intents can never choose a URL. */
final class StudyWebPolicy {
    private StudyWebPolicy() {}

    static String startUrl(String origin, boolean debug) {
        return url(origin, debug, null);
    }

    static String url(String origin, boolean debug, String destination) {
        String path = "/";
        if ("tutor".equals(destination)) path = "/ai-tutor";
        else if ("library".equals(destination)) path = "/library";
        else if ("scan".equals(destination)) path = "/scan";
        if (debug && "https://ilmai.study".equals(origin)) return origin + path + "?source=android";
        if ("https://app.ilmai.study".equals(origin) || "https://play.ilmai.study".equals(origin))
            return origin + path + "?source=android";
        return "";
    }
}
