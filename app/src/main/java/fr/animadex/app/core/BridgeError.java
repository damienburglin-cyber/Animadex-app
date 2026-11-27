package fr.animadex.app.core;

/* A request the bridge answers with {ok: false, err: code}. */
final class BridgeError extends Exception {
    final String code;

    BridgeError(String code) {
        super(code);
        this.code = code;
    }
}
