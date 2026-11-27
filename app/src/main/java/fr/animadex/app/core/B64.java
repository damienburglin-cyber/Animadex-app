package fr.animadex.app.core;

/* Standard base64 with padding, no line breaks. java.util.Base64 only exists from Android 8 (API 26). */
public final class B64 {
    private static final char[] ABC = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    private B64() { }

    public static String encode(byte[] b) {
        StringBuilder s = new StringBuilder((b.length + 2) / 3 * 4);
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 0xFF) << 16 | (i + 1 < b.length ? (b[i + 1] & 0xFF) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 0xFF : 0);
            s.append(ABC[n >> 18 & 63]).append(ABC[n >> 12 & 63]);
            s.append(i + 1 < b.length ? ABC[n >> 6 & 63] : '=');
            s.append(i + 2 < b.length ? ABC[n & 63] : '=');
        }
        return s.toString();
    }
}
