package fr.animadex.app.core;

import java.net.URI;

/* The shell's main frame never leaves https://claude.ai, sign-in included (BR-38): only the artifact of the shell's
   link sees the bridge and the kept photos. Any other link opens in the phone's browser. */
public final class Navigation {
    private Navigation() { }

    public static boolean staysInApp(String url) {
        if (url == null) return false;
        URI u;
        try { u = new URI(url); } catch (Exception e) { return false; }
        return "https".equalsIgnoreCase(u.getScheme()) && u.getRawUserInfo() == null
            && (u.getPort() == -1 || u.getPort() == 443) && "claude.ai".equalsIgnoreCase(u.getHost());
    }
}
