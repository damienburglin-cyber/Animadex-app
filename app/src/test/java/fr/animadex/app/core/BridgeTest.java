package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class BridgeTest {
    static final String ARTIFACT = "https://a1b2.frame.claudeusercontent.com";

    /* The network is a double: it records each request and plays the queued answers (a Response or an IOException). */
    final List<String> requested = new ArrayList<>();
    final List<Map<String, String>> sentHeaders = new ArrayList<>();
    final ArrayDeque<Object> answers = new ArrayDeque<>();
    boolean online = true;
    Bridge bridge;
    PhotoStore store;

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    @Before
    public void setUp() throws Exception {
        store = new PhotoStore(tmp.newFolder("kept"));
        Transport transport = (url, headers) -> {
            requested.add(url);
            sentHeaders.add(headers);
            Object a = answers.poll();
            if (a instanceof IOException) throw (IOException) a;
            return (Response) a;
        };
        bridge = new Bridge("0.1.0", transport, () -> online, store, Runnable::run);
    }

    JSONObject ask(String origin, String message) throws Exception {
        List<String> out = new ArrayList<>();
        bridge.handle(origin, message, out::add);
        assertTrue("one reply at most", out.size() <= 1);
        return out.isEmpty() ? null : new JSONObject(out.get(0));
    }

    JSONObject ask(String message) throws Exception { return ask(ARTIFACT, message); }

    static Response response(int status, byte[] body, String... headers) throws Exception {
        Map<String, List<String>> h = new LinkedHashMap<>();
        for (int i = 0; i < headers.length; i += 2) h.computeIfAbsent(headers[i], k -> new ArrayList<>()).add(headers[i + 1]);
        return new Response(status, h, -1, new ByteArrayInputStream(body), null);
    }

    @Test
    public void t3_httpUrlIsRefusedHttpsOnlyWithoutAnyRequest() throws Exception {
        JSONObject r = ask("{\"id\":\"k1\",\"cmd\":\"http\",\"method\":\"GET\",\"url\":\"http://fr.wikipedia.org/\"}");
        assertEquals("k1", r.getString("id"));
        assertFalse(r.getBoolean("ok"));
        assertEquals("https_only", r.getString("err"));
        assertTrue(requested.isEmpty());
    }

    @Test
    public void t4_onlyArtifactOriginsGetAnAnswer() throws Exception {
        String msg = "{\"id\":\"o\",\"cmd\":\"http\",\"url\":\"http://fr.wikipedia.org/\"}";
        assertTrue(ask("https://a1b2.frame.claudeusercontent.com", msg) != null);
        String[] refused = {
            "http://a1b2.frame.claudeusercontent.com",
            "https://frame.claudeusercontent.com",
            "https://a1b2.frame.claudeusercontent.com.evil.com",
            "https://evilframe.claudeusercontent.com",
            "https://claude.ai",
            "https://a1b2.frame.claudeusercontent.com:8443",
            "null",
            null,
        };
        for (String o : refused) assertNull(String.valueOf(o), ask(o, msg));
    }

    void assertErr(String id, String err, JSONObject r) throws Exception {
        assertEquals(id, r.getString("id"));
        assertFalse(r.getBoolean("ok"));
        assertEquals(err, r.getString("err"));
    }

    @Test
    public void t5_unreadableRequestsGetBadRequestAndDoNothing() throws Exception {
        keep("kept before".getBytes(), "2026-11-27T09:14:05+01:00", 1764240000000L);
        assertErr("", "bad_request", ask("{not json"));
        assertErr("", "bad_request", ask("[1, 2]"));
        assertErr("a", "bad_request", ask("{\"id\":\"a\",\"cmd\":\"http\",\"method\":\"GET\"}"));
        assertErr("b", "bad_request", ask("{\"id\":\"b\",\"cmd\":\"image\"}"));
        assertErr("c", "bad_request", ask("{\"id\":\"c\",\"cmd\":\"http\",\"method\":\"POST\",\"url\":\"https://fr.wikipedia.org/\"}"));
        assertErr("d", "bad_request", ask("{\"id\":\"d\",\"cmd\":\"pendingPhoto\"}"));
        assertErr("e", "bad_request", ask("{\"id\":\"e\",\"cmd\":\"pendingPhoto\",\"key\":\"../x\"}"));
        assertErr("f", "bad_request", ask("{\"id\":\"f\",\"cmd\":\"ackPhotos\",\"keys\":\"1764240000000-a1\"}"));
        assertErr("g", "bad_request", ask("{\"id\":\"g\",\"cmd\":\"ackPhotos\",\"keys\":[42]}"));
        assertErr("h", "bad_request", ask("{\"id\":\"h\",\"cmd\":\"ackPhotos\"}"));
        assertTrue(requested.isEmpty());
        assertEquals("no photo deleted", 1, store.list().size());
    }

    @Test
    public void t6_unknownCommandKeepsItsId() throws Exception {
        JSONObject r = ask("{\"id\":\"k3f9\",\"cmd\":\"web.open\",\"url\":\"https://fr.wikipedia.org/\"}");
        assertErr("k3f9", "unknown_cmd", r);
        assertEquals(3, r.length());
        assertTrue(requested.isEmpty());
    }

    @Test
    public void t7_userAgentAnimadexIsAddedWhenMissingNeverDoubled() throws Exception {
        answers.add(response(200, "{}".getBytes()));
        answers.add(response(200, "{}".getBytes()));
        ask("{\"id\":\"u1\",\"cmd\":\"http\",\"method\":\"GET\",\"url\":\"https://api.inaturalist.org/v1/taxa?q=Parus%20major\",\"headers\":{\"Accept\":\"application/json\"}}");
        ask("{\"id\":\"u2\",\"cmd\":\"http\",\"url\":\"https://api.inaturalist.org/v1/taxa\",\"headers\":{\"user-agent\":\"Animadex/2\"}}");
        assertEquals(2, sentHeaders.size());
        assertEquals("Animadex", sentHeaders.get(0).get("User-Agent"));
        assertEquals("application/json", sentHeaders.get(0).get("Accept"));
        assertEquals("Animadex/2", sentHeaders.get(1).get("user-agent"));
        assertEquals(1, sentHeaders.get(1).size());
    }

    @Test
    public void t8_httpAnswersOkWhateverTheStatusWithLowercaseHeadersAndUtf8Body() throws Exception {
        answers.add(response(503, "Mésange".getBytes("UTF-8"), null, "HTTP/1.1 503 Service Unavailable",
            "Content-Type", "text/plain; charset=utf-8", "Retry-After", "2", "Vary", "Accept", "Vary", "Origin"));
        JSONObject r = ask("{\"id\":\"h\",\"cmd\":\"http\",\"method\":\"GET\",\"url\":\"https://api.inaturalist.org/v1/taxa\"}");
        assertTrue(r.getBoolean("ok"));
        assertEquals(503, r.getInt("status"));
        JSONObject h = r.getJSONObject("headers");
        assertEquals("text/plain; charset=utf-8", h.getString("content-type"));
        assertEquals("2", h.getString("retry-after"));
        assertEquals("Accept, Origin", h.getString("vary"));
        assertEquals(3, h.length());
        assertEquals("Mésange", r.getString("body"));
    }

    @Test
    public void t9_imageGivesTheBodyInBase64AndNothingForAnErrorPage() throws Exception {
        byte[] jpeg = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F' };
        answers.add(response(200, jpeg, "Content-Type", "image/jpeg"));
        answers.add(response(404, "<html>Not found</html>".getBytes(), "Content-Type", "text/html"));
        String ask = "{\"id\":\"i\",\"cmd\":\"image\",\"url\":\"https://inaturalist-open-data.s3.amazonaws.com/photos/123/medium.jpg\"}";
        JSONObject ok = ask(ask);
        assertTrue(ok.getBoolean("ok"));
        assertEquals(200, ok.getInt("status"));
        assertEquals("image/jpeg", ok.getString("contentType"));
        assertFalse(ok.getString("base64").startsWith("data:"));
        assertTrue(Arrays.equals(jpeg, java.util.Base64.getDecoder().decode(ok.getString("base64"))));
        for (int n = 0; n <= 5; n++) {
            byte[] b = Arrays.copyOf(new byte[] { 'm', (byte) 0xE9, 's', 'a', 'n' }, n);
            assertTrue(Arrays.equals(b, java.util.Base64.getDecoder().decode(B64.encode(b))));
        }
        JSONObject missing = ask(ask);
        assertTrue(missing.getBoolean("ok"));
        assertEquals(404, missing.getInt("status"));
        assertEquals("", missing.getString("base64"));
    }

    /** A body of n bytes that counts what was read from it. */
    static final class Body extends java.io.InputStream {
        final long size;
        long read;

        Body(long size) { this.size = size; }

        @Override public int read() { return read < size ? (int) (read++ & 0x7F) : -1; }

        @Override public int read(byte[] b, int off, int len) {
            if (read >= size) return -1;
            int n = (int) Math.min(len, size - read);
            read += n;
            return n;
        }
    }

    @Test
    public void t10_imageBodyIsCappedAt8MiBAnnouncedOrRead() throws Exception {
        int cap = 8388608;
        String ask = "{\"id\":\"c\",\"cmd\":\"image\",\"url\":\"https://upload.wikimedia.org/a.jpg\"}";
        Body exact = new Body(cap), over = new Body(cap + 1_000_000L), announced = new Body(9 * 1024 * 1024);
        answers.add(new Response(200, new LinkedHashMap<>(), -1, exact, null));
        answers.add(new Response(200, new LinkedHashMap<>(), -1, over, null));
        answers.add(new Response(200, new LinkedHashMap<>(), 9 * 1024 * 1024, announced, null));
        JSONObject first = ask(ask);
        assertTrue(first.getBoolean("ok"));
        assertEquals((cap + 2) / 3 * 4, first.getString("base64").length());
        assertErr("c", "too_large", ask(ask));
        assertTrue("reading stops at the cap", over.read <= cap + 1);
        assertErr("c", "too_large", ask(ask));
        assertEquals(0, announced.read);
    }

    @Test
    public void t11_networkErrorsAreOfflineExceptTimeouts() throws Exception {
        String ask = "{\"id\":\"n\",\"cmd\":\"http\",\"url\":\"https://fr.wikipedia.org/w/api.php\"}";
        online = false;
        assertErr("n", "offline", ask(ask));
        assertTrue("no request without a network", requested.isEmpty());
        online = true;
        answers.add(new java.net.UnknownHostException("fr.wikipedia.org"));
        assertErr("n", "offline", ask(ask));
        answers.add(new java.net.SocketTimeoutException("read timed out"));
        assertErr("n", "timeout", ask(ask));
        answers.add(new java.net.SocketException("Connection reset"));
        assertErr("n", "offline", ask(ask));
        answers.add(new javax.net.ssl.SSLHandshakeException("captive portal certificate"));
        assertErr("n", "offline", ask(ask));
        java.io.InputStream slow = new java.io.InputStream() {
            @Override public int read() throws java.io.IOException { throw new java.net.SocketTimeoutException("read timed out"); }
        };
        answers.add(new Response(200, new LinkedHashMap<>(), -1, slow, null));
        assertErr("n", "timeout", ask(ask));
        assertEquals(5, requested.size());
    }

    @Test
    public void t12_redirectsAreFollowedOnlyToAllowedHostsAndAtMostFive() throws Exception {
        String ask = "{\"id\":\"r\",\"cmd\":\"image\",\"url\":\"https://commons.wikimedia.org/wiki/Special:FilePath/x.jpg\"}";
        answers.add(response(302, new byte[0], "Location", "https://upload.wikimedia.org/wikipedia/commons/x.jpg"));
        answers.add(response(200, new byte[] { 1, 2, 3 }, "Content-Type", "image/jpeg"));
        JSONObject followed = ask(ask);
        assertTrue(followed.getBoolean("ok"));
        assertEquals("AQID", followed.getString("base64"));
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/x.jpg", requested.get(1));

        requested.clear();
        answers.add(response(301, new byte[0], "Location", "https://example.org/x.jpg"));
        assertErr("r", "host_not_allowed", ask(ask));
        assertEquals("no request toward the refused target", 1, requested.size());

        requested.clear();
        answers.add(response(302, new byte[0], "Location", "http://upload.wikimedia.org/x.jpg"));
        assertErr("r", "host_not_allowed", ask(ask));

        requested.clear();
        for (int i = 0; i < 6; i++) answers.add(response(307, new byte[0], "Location", "/wiki/Special:FilePath/x" + i + ".jpg"));
        answers.add(response(200, new byte[] { 1 }));
        assertErr("r", "too_many_redirects", ask(ask));
        assertEquals(6, requested.size());
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/x0.jpg", requested.get(1));
        answers.clear();
    }

    static final byte[] PHOTO_A = "photo A, a great tit on a branch".getBytes();
    static final byte[] PHOTO_B = "photo B, a robin".getBytes();

    static String sha256(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
        return s.toString();
    }

    PhotoStore.Kept keep(byte[] bytes, String takenAt, long now) throws Exception {
        return store.keep(new ByteArrayInputStream(bytes), "image/jpeg", takenAt, null, now);
    }

    @Test
    public void t19_pendingPhotosListsKeptPhotosInOrderWithoutTheirBytes() throws Exception {
        JSONObject empty = ask("{\"id\":\"p0\",\"cmd\":\"pendingPhotos\"}");
        assertTrue(empty.getBoolean("ok"));
        assertEquals(0, empty.getJSONArray("photos").length());

        PhotoStore.Kept a = keep(PHOTO_A, "2026-11-27T09:14:05+01:00", 1764240000000L);
        store.setPosition(a.key, new PhotoStore.Position(48.08, 7.36, 25.0));
        keep(PHOTO_B, "2026-11-27T09:19:40+01:00", 1764240300000L);

        JSONArray photos = ask("{\"id\":\"p1\",\"cmd\":\"pendingPhotos\"}").getJSONArray("photos");
        assertEquals(2, photos.length());
        JSONObject first = photos.getJSONObject(0), second = photos.getJSONObject(1);
        assertEquals(a.key, first.getString("key"));
        assertTrue(first.getString("key").startsWith("1764240000000-"));
        assertEquals(sha256(PHOTO_A), first.getString("sha256"));
        assertEquals("2026-11-27T09:14:05+01:00", first.getString("takenAt"));
        assertEquals(PHOTO_A.length, first.getLong("size"));
        JSONObject pos = first.getJSONObject("position");
        assertEquals(48.08, pos.getDouble("lat"), 1e-9);
        assertEquals(7.36, pos.getDouble("lon"), 1e-9);
        assertEquals(25.0, pos.getDouble("accuracy"), 1e-9);
        assertEquals(sha256(PHOTO_B), second.getString("sha256"));
        assertEquals("2026-11-27T09:19:40+01:00", second.getString("takenAt"));
        assertTrue(second.isNull("position"));
        assertFalse(first.has("base64"));
        assertEquals(5, second.length());
    }

    @Test
    public void t20_pendingPhotoGivesTheBytesAndAckDeletesOnlyKnownKeys() throws Exception {
        PhotoStore.Kept a = keep(PHOTO_A, "2026-11-27T09:14:05+01:00", 1764240000000L);
        PhotoStore.Kept b = keep(PHOTO_B, "2026-11-27T09:19:40+01:00", 1764240300000L);

        JSONObject got = ask("{\"id\":\"g1\",\"cmd\":\"pendingPhoto\",\"key\":\"" + a.key + "\"}");
        assertTrue(got.getBoolean("ok"));
        assertEquals("image/jpeg", got.getString("contentType"));
        assertTrue(Arrays.equals(PHOTO_A, java.util.Base64.getDecoder().decode(got.getString("base64"))));
        assertErr("g2", "not_found", ask("{\"id\":\"g2\",\"cmd\":\"pendingPhoto\",\"key\":\"1764240000000-ffffff\"}"));

        JSONObject ack = ask("{\"id\":\"g3\",\"cmd\":\"ackPhotos\",\"keys\":[\"" + a.key + "\",\"1764240000000-ffffff\"]}");
        assertTrue(ack.getBoolean("ok"));
        assertEquals(1, ack.getInt("deleted"));

        JSONArray left = ask("{\"id\":\"g4\",\"cmd\":\"pendingPhotos\"}").getJSONArray("photos");
        assertEquals(1, left.length());
        assertEquals(b.key, left.getJSONObject(0).getString("key"));
        assertErr("g5", "not_found", ask("{\"id\":\"g5\",\"cmd\":\"pendingPhoto\",\"key\":\"" + a.key + "\"}"));
        assertEquals("no file left for the acknowledged photo", 2, tmp.getRoot().toPath().resolve("kept").toFile().list().length);
    }
}
