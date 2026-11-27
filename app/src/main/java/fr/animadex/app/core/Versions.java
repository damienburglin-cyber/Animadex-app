package fr.animadex.app.core;

/* Version comparison for updates (BR-15): number by number, leading v ignored, a missing number counts 0,
   non-digits inside a number ignored. */
public final class Versions {
    private Versions() { }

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
