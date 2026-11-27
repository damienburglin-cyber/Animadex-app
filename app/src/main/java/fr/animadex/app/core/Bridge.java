package fr.animadex.app.core;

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
    private final Transport transport;
    private final NetState net;
    private final Executor work;

    public Bridge(String version, Transport transport, NetState net, Executor work) {
        this.version = version;
        this.transport = transport;
        this.net = net;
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
                return fail(id, err);
            }
            case "pendingPhoto":
                if (!isKey(in.opt("key"))) return fail(id, "bad_request");
                return fail(id, "not_found");
            case "ackPhotos": {
                JSONArray keys = in.optJSONArray("keys");
                if (keys == null) return fail(id, "bad_request");
                for (int i = 0; i < keys.length(); i++) if (!isKey(keys.opt(i))) return fail(id, "bad_request");
                return fail(id, "not_found");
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
