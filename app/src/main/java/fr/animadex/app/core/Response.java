package fr.animadex.app.core;

import java.io.Closeable;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/* One HTTP answer as the transport got it. Header names as received; a null name is the status line. */
public final class Response implements Closeable {
    public final int status;
    public final Map<String, List<String>> headers;
    /** -1 when the server did not announce it. */
    public final long contentLength;
    public final InputStream body;
    private final Runnable onClose;

    public Response(int status, Map<String, List<String>> headers, long contentLength, InputStream body, Runnable onClose) {
        this.status = status;
        this.headers = headers;
        this.contentLength = contentLength;
        this.body = body;
        this.onClose = onClose;
    }

    @Override
    public void close() {
        try { if (body != null) body.close(); } catch (Exception ignored) { }
        if (onClose != null) onClose.run();
    }
}
