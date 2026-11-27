package fr.animadex.app.core;

import java.net.URI;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/* The hosts the bridge may reach for the page (docs/bridge.md). Anything else is refused before any network
   access, so the bridge never becomes an open proxy for any artifact page (BR-5). */
public final class Hosts {
    public static final Set<String> ALLOWED = new HashSet<>(Arrays.asList(
        "api.inaturalist.org", "inaturalist-open-data.s3.amazonaws.com", "static.inaturalist.org",
        "fr.wikipedia.org", "www.wikidata.org", "commons.wikimedia.org", "upload.wikimedia.org",
        "nominatim.openstreetmap.org"));

    private Hosts() { }

    /** null when the URL may be fetched, otherwise the bridge error: "https_only", "host_not_allowed" or "bad_request". */
    public static String check(String url) {
        URI u;
        try { u = new URI(url); } catch (Exception e) { return "bad_request"; }
        if (!"https".equalsIgnoreCase(u.getScheme())) return "https_only";
        String host = u.getHost();
        if (host == null || u.getRawUserInfo() != null) return "host_not_allowed";
        if (u.getPort() != -1 && u.getPort() != 443) return "host_not_allowed";
        return ALLOWED.contains(host.toLowerCase(Locale.ROOT)) ? null : "host_not_allowed";
    }
}
