package fr.animadex.app.core;

import org.json.JSONArray;
import org.json.JSONObject;

/* org.json without the checked JSONException of Android's copy (the JVM tests use the Maven one). */
final class Json {
    private Json() { }

    static JSONObject obj(String text) {
        try {
            Object o = new org.json.JSONTokener(text).nextValue();
            return o instanceof JSONObject ? (JSONObject) o : null;
        } catch (Exception e) { return null; }
    }

    static JSONObject put(JSONObject o, String key, Object value) {
        try { o.put(key, value == null ? JSONObject.NULL : value); } catch (Exception ignored) { }
        return o;
    }

    static JSONArray add(JSONArray a, Object value) { a.put(value); return a; }

    /** The value when it is a string, otherwise null (absent, JSON null, number...). */
    static String str(JSONObject o, String key) {
        Object v = o.opt(key);
        return v instanceof String ? (String) v : null;
    }
}
