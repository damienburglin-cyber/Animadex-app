package fr.animadex.app.core;

import java.util.concurrent.Executor;
import org.json.JSONObject;

/* The AnimadexAppMsg bridge (docs/bridge.md): the page posts {id, cmd, ...}, the shell answers {id, ok, ...}.
   Every request runs on the work executor, never on the UI thread (BR-10); the reply goes back with its id. */
public final class Bridge {
    public interface Reply { void send(String json); }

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
        String id = Json.str(in, "id");
        if (id == null) id = "";
        String err = Hosts.check(Json.str(in, "url"));
        return fail(id, err);
    }

    static JSONObject fail(String id, String err) {
        return Json.put(Json.put(Json.put(new JSONObject(), "id", id), "ok", false), "err", err);
    }
}
