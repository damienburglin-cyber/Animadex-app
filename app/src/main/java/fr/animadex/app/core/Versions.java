package fr.animadex.app.core;

import org.json.JSONArray;
import org.json.JSONObject;

/* Version comparison for updates (BR-15): number by number, leading v ignored, a missing number counts 0,
   non-digits inside a number ignored. */
public final class Versions {
    private Versions() { }

    /** An update to offer: version without its v, the .apk to download, the release notes (CHANGELOG section). */
    public static final class Offer {
        public final String version, apkUrl, notes;

        Offer(String version, String apkUrl, String notes) {
            this.version = version;
            this.apkUrl = apkUrl;
            this.notes = notes;
        }
    }

    /** The offer from GitHub's latest release, or null: not strictly newer, or no .apk attached (BR-15). */
    public static Offer offer(JSONObject release, String installed) {
        if (release == null) return null;
        String tag = strip(release.optString("tag_name", ""));
        if (tag.isEmpty() || !newer(tag, installed)) return null;
        JSONArray assets = release.optJSONArray("assets");
        String apk = null;
        for (int i = 0; assets != null && i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a != null && a.optString("name", "").endsWith(".apk")) apk = a.optString("browser_download_url", "");
        }
        if (apk == null || !apk.startsWith("https://")) return null;
        return new Offer(tag, apk, release.optString("body", "").trim());
    }

    /** True when candidate is strictly newer than installed. */
    public static boolean newer(String candidate, String installed) {
        String[] x = strip(candidate).split("\\."), y = strip(installed).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? number(x[i]) : 0, q = i < y.length ? number(y[i]) : 0;
            if (p != q) return p > q;
        }
        return false;
    }

    private static String strip(String v) {
        v = v == null ? "" : v.trim();
        return v.startsWith("v") || v.startsWith("V") ? v.substring(1) : v;
    }

    private static long number(String s) {
        String d = s.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return 0;
        try { return Long.parseLong(d); } catch (NumberFormatException e) { return 0; }
    }
}
