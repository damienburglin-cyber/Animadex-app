package fr.animadex.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/* The network side of http and image: one GET for the page, with the Animadex User-Agent (D-34). */
final class Fetcher {
    static final class Fetched {
        final Response response;
        final byte[] body;

        Fetched(Response response, byte[] body) {
            this.response = response;
            this.body = body;
        }
    }

    private final Transport transport;

    Fetcher(Transport transport) {
        this.transport = transport;
    }

    /** The page's headers as given; User-Agent: Animadex when it has none (BR-6). */
    static Map<String, String> headers(Map<String, String> fromPage) {
        Map<String, String> h = new LinkedHashMap<>(fromPage);
        for (String k : h.keySet()) if ("user-agent".equalsIgnoreCase(k)) return h;
        h.put("User-Agent", "Animadex");
        return h;
    }

    Fetched get(String url, Map<String, String> fromPage) throws BridgeError {
        try (Response r = transport.get(url, headers(fromPage))) {
            return new Fetched(r, read(r.body));
        } catch (IOException e) {
            throw new BridgeError("offline");
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }
}
