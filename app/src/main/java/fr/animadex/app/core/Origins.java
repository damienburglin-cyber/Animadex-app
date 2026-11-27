package fr.animadex.app.core;

import java.net.URI;
import java.util.Locale;

/* Pages served as claude.ai artifacts. The WebView already limits AnimadexAppMsg to these origins; the shell checks
   every message again (BR-3): https, at least one name before .frame.claudeusercontent.com, default port. */
public final class Origins {
    public static final String ARTIFACT_RULE = "https://*.frame.claudeusercontent.com";
    private static final String SUFFIX = ".frame.claudeusercontent.com";

    private Origins() { }

    public static boolean isArtifact(String origin) {
        if (origin == null) return false;
        URI u;
        try { u = new URI(origin); } catch (Exception e) { return false; }
        if (!"https".equals(u.getScheme()) || u.getRawUserInfo() != null) return false;
        if (u.getPort() != -1 && u.getPort() != 443) return false;
        String host = u.getHost();
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        return host.endsWith(SUFFIX) && host.length() > SUFFIX.length();
    }
}
