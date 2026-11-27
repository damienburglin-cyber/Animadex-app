package fr.animadex.app.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/* The network side of http and image: one GET for the page, with the Animadex User-Agent (D-34).
   Without an active network nothing is tried: offline at once (BR-9). */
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
    private final NetState net;

    Fetcher(Transport transport, NetState net) {
        this.transport = transport;
        this.net = net;
    }

    /** The page's headers as given; User-Agent: Animadex when it has none (BR-6). */
    static Map<String, String> headers(Map<String, String> fromPage) {
        Map<String, String> h = new LinkedHashMap<>(fromPage);
        for (String k : h.keySet()) if ("user-agent".equalsIgnoreCase(k)) return h;
        h.put("User-Agent", "Animadex");
        return h;
    }

    /** The image cap: 8 MiB, announced by Content-Length or found while reading (BR-8). */
    static final long IMAGE_CAP = 8L * 1024 * 1024;

    /** errorBody false: a status outside 2xx gives an empty body, never an error page (image, BR-8).
        cap: the largest body accepted, -1 for none; beyond it, too_large and reading stops at the cap.
        Redirects are followed here, each target checked like the first URL before any request (BR-24). */
    Fetched get(String url, Map<String, String> fromPage, boolean errorBody, long cap) throws BridgeError {
        if (!net.online()) throw new BridgeError("offline");
        Map<String, String> headers = headers(fromPage);
        String current = url;
        for (int redirects = 0; ; redirects++) {
            try (Response r = transport.get(current, headers)) {
                String next = redirectTarget(current, r);
                if (next != null) {
                    if (Hosts.check(next) != null) throw new BridgeError("host_not_allowed");
                    if (redirects == MAX_REDIRECTS) throw new BridgeError("too_many_redirects");
                    current = next;
                    continue;
                }
                boolean success = r.status >= 200 && r.status < 300;
                if (!success && !errorBody) return new Fetched(r, new byte[0]);
                if (cap >= 0 && r.contentLength > cap) throw new BridgeError("too_large");
                return new Fetched(r, read(r.body, cap));
            } catch (SocketTimeoutException e) {
                throw new BridgeError("timeout");
            } catch (IOException e) {
                // Unknown host, connection cut, TLS error of a Wi-Fi portal: all mean no usable network (BR-9, BR-26).
                throw new BridgeError("offline");
            }
        }
    }

    static final int MAX_REDIRECTS = 5;

    /** The absolute URL a 3xx answer sends to, or null when it is not a redirect. */
    private static String redirectTarget(String from, Response r) {
        if (r.status != 301 && r.status != 302 && r.status != 303 && r.status != 307 && r.status != 308) return null;
        String location = header(r, "Location");
        if (location == null) return null;
        try { return new URI(from).resolve(location.trim()).toString(); } catch (Exception e) { return "invalid:"; }
    }

    static String header(Response r, String name) {
        if (r.headers != null) for (Map.Entry<String, java.util.List<String>> e : r.headers.entrySet())
            if (name.equalsIgnoreCase(e.getKey()) && e.getValue() != null && !e.getValue().isEmpty()) return e.getValue().get(0);
        return null;
    }

    private static byte[] read(InputStream in, long cap) throws IOException, BridgeError {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (in == null) return out.toByteArray();
        byte[] buf = new byte[16384];
        long total = 0;
        while (true) {
            int want = cap < 0 ? buf.length : (int) Math.min(buf.length, cap + 1 - total);
            int n = in.read(buf, 0, want);
            if (n < 0) break;
            total += n;
            if (cap >= 0 && total > cap) throw new BridgeError("too_large");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
