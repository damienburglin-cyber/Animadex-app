package fr.animadex.app.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/* The AnimadexAppMsg bridge (docs/bridge.md): the page posts {id, cmd, ...}, the shell answers {id, ok, ...}.
   Every request runs on the work executor, never on the UI thread (BR-10); the reply goes back with its id. */
public final class Bridge {
    public interface Reply { void send(String json); }

    public static final String[] CMDS = { "hello", "http", "image", "pendingPhotos", "pendingPhoto", "ackPhotos" };

    /** A kept photo's key: letters, digits and dashes only, so it can never name a file outside the store. */
    static final Pattern KEY = Pattern.compile("[0-9A-Za-z][0-9A-Za-z-]{0,63}");

    private final String version;
    private final Fetcher fetcher;
    private final PhotoStore photos;
    private final Executor work;

    public Bridge(String version, Transport transport, NetState net, PhotoStore photos, Executor work) {
        this.version = version;
        this.photos = photos;
        this.fetcher = new Fetcher(transport, net);
        this.work = work;
    }

    /** A message from any origin other than an artifact's is ignored, without an answer (BR-3). */
    public void handle(String origin, String message, Reply reply) {
        if (!Origins.isArtifact(origin)) return;
        work.execute(() -> reply.send(answer(message).toString()));
    }

    JSONObject answer(String message) {
        JSONObject in = Json.obj(message);
        if (in == null) return fail("", "bad_request");
        String id = Json.str(in, "id");
        if (id == null) id = "";
        String cmd = Json.str(in, "cmd");
        switch (cmd == null ? "" : cmd) {
            case "http":
            case "image": {
                String url = Json.str(in, "url");
                if (url == null || url.isEmpty()) return fail(id, "bad_request");
                if ("http".equals(cmd) && !"GET".equals(in.opt("method") == null ? "GET" : in.opt("method"))) return fail(id, "bad_request");
                String err = Hosts.check(url);
                if (err != null) return fail(id, err);
                try {
                    boolean image = "image".equals(cmd);
                    Fetcher.Fetched f = fetcher.get(url, pageHeaders(in.optJSONObject("headers")), !image, image ? Fetcher.IMAGE_CAP : -1);
                    JSONObject out = Json.put(res(id, true), "status", f.response.status);
                    if (image) {
                        String type = Fetcher.header(f.response, "Content-Type");
                        Json.put(out, "contentType", type == null ? "" : type);
                        return Json.put(out, "base64", B64.encode(f.body));
                    }
                    Json.put(out, "headers", responseHeaders(f.response.headers));
                    return Json.put(out, "body", new String(f.body, UTF8));
                } catch (BridgeError e) {
                    return fail(id, e.code);
                }
            }
            case "pendingPhotos": {
                JSONArray list = new JSONArray();
                for (PhotoStore.Photo p : photos.list()) list.put(p.listing());
                return Json.put(res(id, true), "photos", list);
            }
            case "pendingPhoto":
                if (!isKey(in.opt("key"))) return fail(id, "bad_request");
                PhotoStore.Photo p = photos.find((String) in.opt("key"));
                if (p == null) return fail(id, "not_found");
                try {
                    String base64 = B64.encode(photos.bytes(p));
                    return Json.put(Json.put(res(id, true), "contentType", p.contentType), "base64", base64);
                } catch (IOException e) {
                    return fail(id, "not_found");
                }
            case "ackPhotos": {
                JSONArray keys = in.optJSONArray("keys");
                if (keys == null) return fail(id, "bad_request");
                List<String> list = new ArrayList<>();
                for (int i = 0; i < keys.length(); i++) {
                    if (!isKey(keys.opt(i))) return fail(id, "bad_request");
                    list.add((String) keys.opt(i));
                }
                return Json.put(res(id, true), "deleted", photos.ack(list));
            }
            case "hello": {
                JSONArray cmds = new JSONArray();
                for (String c : CMDS) cmds.put(c);
                return Json.put(Json.put(res(id, true), "app", version), "cmds", cmds);
            }
            default:
                return fail(id, "unknown_cmd");
        }
    }

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private static Map<String, String> pageHeaders(JSONObject h) {
        Map<String, String> m = new LinkedHashMap<>();
        if (h == null) return m;
        for (Iterator<String> it = h.keys(); it.hasNext(); ) {
            String k = it.next();
            Object v = h.opt(k);
            if (v != null && v != JSONObject.NULL) m.put(k, String.valueOf(v));
        }
        return m;
    }

    /** Names in lower case, repeated headers joined by ", ", the status line (null name) left out (BR-7). */
    static JSONObject responseHeaders(Map<String, List<String>> headers) {
        Map<String, String> joined = new LinkedHashMap<>();
        if (headers != null) for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            String name = e.getKey().toLowerCase(Locale.ROOT);
            for (String v : e.getValue()) {
                String before = joined.get(name);
                joined.put(name, before == null ? v : before + ", " + v);
            }
        }
        JSONObject o = new JSONObject();
        for (Map.Entry<String, String> e : joined.entrySet()) Json.put(o, e.getKey(), e.getValue());
        return o;
    }

    private static boolean isKey(Object k) {
        return k instanceof String && KEY.matcher((String) k).matches();
    }

    static JSONObject res(String id, boolean ok) {
        return Json.put(Json.put(new JSONObject(), "id", id), "ok", ok);
    }

    static JSONObject fail(String id, String err) {
        return Json.put(res(id, false), "err", err);
    }
}
