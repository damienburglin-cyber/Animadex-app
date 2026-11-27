package fr.animadex.app.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

/* The photos taken or chosen without network (D-40), kept in the shell's private storage until the page
   acknowledges them (BR-31 to BR-35). Each photo is two files: <key>.photo (the bytes as taken) and <key>.json
   (sha256, takenAt, position, size, contentType, order). The .json is written last: a photo without it is not kept. */
public final class PhotoStore {
    /** KEPT: a new photo; SAME: these bytes are already kept (BR-32), key is the kept one;
        FULL: the phone's storage could not take it (BR-35), nothing kept, no file left. */
    public enum Outcome { KEPT, SAME, FULL }

    /** Opens a file for writing; a test double can make the disk fill up. */
    public interface Sink { OutputStream open(File f) throws IOException; }

    public static final class Kept {
        public final Outcome outcome;
        public final String key;

        Kept(Outcome outcome, String key) {
            this.outcome = outcome;
            this.key = key;
        }
    }

    public static final class Position {
        public final double lat, lon;
        /** Metres; null when unknown (EXIF of a gallery photo). */
        public final Double accuracy;

        public Position(double lat, double lon, Double accuracy) {
            this.lat = lat;
            this.lon = lon;
            this.accuracy = accuracy;
        }

        JSONObject json() {
            return Json.put(Json.put(Json.put(new JSONObject(), "lat", lat), "lon", lon), "accuracy", accuracy);
        }
    }

    public static final class Photo {
        public final String key, sha256, takenAt, contentType;
        public final Position position;
        public final long size, order;

        Photo(String key, String sha256, String takenAt, Position position, long size, String contentType, long order) {
            this.key = key;
            this.sha256 = sha256;
            this.takenAt = takenAt;
            this.position = position;
            this.size = size;
            this.contentType = contentType;
            this.order = order;
        }

        /** What pendingPhotos gives the page: no bytes (BR-34). */
        public JSONObject listing() {
            JSONObject o = Json.put(Json.put(new JSONObject(), "key", key), "sha256", sha256);
            Json.put(o, "takenAt", takenAt);
            Json.put(o, "position", position == null ? null : position.json());
            return Json.put(o, "size", size);
        }

        JSONObject json() {
            return Json.put(Json.put(listing(), "contentType", contentType), "order", order);
        }

        static Photo from(JSONObject o) {
            JSONObject p = o.optJSONObject("position");
            Position pos = p == null ? null
                : new Position(p.optDouble("lat"), p.optDouble("lon"), p.isNull("accuracy") ? null : p.optDouble("accuracy"));
            return new Photo(o.optString("key", ""), o.optString("sha256", ""), o.optString("takenAt", ""), pos,
                o.optLong("size"), o.optString("contentType", "image/jpeg"), o.optLong("order"));
        }
    }

    private final File dir;
    private final Sink sink;

    public PhotoStore(File dir) {
        this(dir, FileOutputStream::new);
    }

    public PhotoStore(File dir, Sink sink) {
        this.dir = dir;
        this.sink = sink;
        tidy();
    }

    /** Removes what a crash may have left half-written: .part files, and a .photo without its .json. */
    private void tidy() {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String n = f.getName();
            if (n.endsWith(".part")) f.delete();
            else if (n.endsWith(".photo") && !new File(dir, n.substring(0, n.length() - 6) + ".json").exists()) f.delete();
        }
    }

    /** Keeps the photo read from in. now: the clock, in milliseconds, which starts the key.
        A failure to write (the phone's storage is full) gives FULL; a failure to read in is thrown. */
    public synchronized Kept keep(InputStream in, String contentType, String takenAt, Position position, long now) throws IOException {
        dir.mkdirs();
        File part = new File(dir, "incoming-" + now + ".part");
        MessageDigest sha = sha256();
        long size = 0;
        OutputStream out = null;
        try {
            out = sink.open(part);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                sha.update(buf, 0, n);
                try { out.write(buf, 0, n); } catch (IOException e) { return full(out, part, null); }
                size += n;
            }
            try { out.close(); } catch (IOException e) { return full(null, part, null); }
            out = null;
        } catch (IOException e) {
            if (out == null) return full(null, part, null);   // could not even create the file
            close(out);
            part.delete();
            throw e;                                         // reading the photo failed: not a storage problem
        }
        String hex = hex(sha.digest());
        for (Photo p : list()) if (p.sha256.equals(hex)) {
            part.delete();
            return new Kept(Outcome.SAME, p.key);
        }
        String key = now + "-" + hex.substring(0, 6);
        while (new File(dir, key + ".photo").exists()) key = key + "x";
        File photo = new File(dir, key + ".photo");
        if (!part.renameTo(photo)) return full(null, part, null);
        long order = 0;
        for (Photo p : list()) order = Math.max(order, p.order);
        try {
            writeMeta(new Photo(key, hex, takenAt, position, size, contentType == null ? "image/jpeg" : contentType, order + 1));
        } catch (IOException e) {
            return full(null, photo, new File(dir, key + ".json.part"));
        }
        return new Kept(Outcome.KEPT, key);
    }

    private static Kept full(OutputStream out, File a, File b) {
        close(out);
        if (a != null) a.delete();
        if (b != null) b.delete();
        return new Kept(Outcome.FULL, null);
    }

    private static void close(OutputStream out) {
        try { if (out != null) out.close(); } catch (IOException ignored) { }
    }

    /** The position, found after the confirmation (BR-31: up to 10 s). */
    public synchronized void setPosition(String key, Position position) throws IOException {
        Photo p = find(key);
        if (p == null) return;
        writeMeta(new Photo(p.key, p.sha256, p.takenAt, position, p.size, p.contentType, p.order));
    }

    /** The photo with its bytes, whole (BR-34), or null for an unknown key. */
    public synchronized Photo find(String key) {
        for (Photo p : list()) if (p.key.equals(key)) return p;
        return null;
    }

    public synchronized byte[] bytes(Photo p) throws IOException {
        return readAll(new File(dir, p.key + ".photo"));
    }

    /** Deletes these photos, ignoring unknown keys; the number deleted. The .json goes first: never listed half-gone. */
    public synchronized int ack(List<String> keys) {
        int deleted = 0;
        for (String key : keys) {
            if (find(key) == null) continue;
            if (!new File(dir, key + ".json").delete()) continue;
            new File(dir, key + ".photo").delete();
            deleted++;
        }
        return deleted;
    }

    /** The kept photos in their order of entry. */
    public synchronized List<Photo> list() {
        List<Photo> photos = new ArrayList<>();
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) {
            if (!f.getName().endsWith(".json")) continue;
            try {
                JSONObject o = Json.obj(new String(readAll(f), "UTF-8"));
                if (o != null) photos.add(Photo.from(o));
            } catch (IOException ignored) { }
        }
        Collections.sort(photos, (a, b) -> Long.compare(a.order, b.order));
        return photos;
    }

    private void writeMeta(Photo p) throws IOException {
        File part = new File(dir, p.key + ".json.part");
        OutputStream out = sink.open(part);
        try {
            out.write(p.json().toString().getBytes("UTF-8"));
            out.close();
        } catch (IOException e) {
            close(out);
            part.delete();
            throw e;
        }
        if (!part.renameTo(new File(dir, p.key + ".json"))) {
            part.delete();
            throw new IOException("rename failed");
        }
    }

    private static byte[] readAll(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }
}
