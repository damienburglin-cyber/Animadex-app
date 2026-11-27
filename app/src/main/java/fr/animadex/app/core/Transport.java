package fr.animadex.app.core;

import java.io.IOException;
import java.util.Map;

/* One GET, redirects not followed: the bridge follows them itself to check every target (BR-24). */
public interface Transport {
    Response get(String url, Map<String, String> headers) throws IOException;
}
