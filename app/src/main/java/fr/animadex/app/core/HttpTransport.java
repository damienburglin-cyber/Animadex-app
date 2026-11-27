package fr.animadex.app.core;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/* The real network: one GET by HttpURLConnection, redirects left to Fetcher, delays 10 s to connect and 15 s to read
   (BR-9). Error statuses give their body too (getErrorStream). */
public final class HttpTransport implements Transport {
    @Override
    public Response get(String url, Map<String, String> headers) throws IOException {
        final HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
        try {
            int status = c.getResponseCode();
            InputStream body = status >= 400 ? c.getErrorStream() : c.getInputStream();
            if (body == null) body = new ByteArrayInputStream(new byte[0]);
            return new Response(status, c.getHeaderFields(), c.getContentLengthLong(), body, c::disconnect);
        } catch (IOException e) {
            c.disconnect();
            throw e;
        }
    }
}
