package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class VersionsTest {
    @Test
    public void t13_aStrictlyNewerVersionIsOffered() throws Exception {
        assertTrue(Versions.newer("0.10.0", "0.9.0"));
        assertTrue(Versions.newer("v0.2.0", "0.1.0"));
        assertTrue(Versions.newer("0.2.1", "0.2"));
    }

    @Test
    public void t14_anEqualOrOlderVersionIsNeverOffered() throws Exception {
        assertFalse(Versions.newer("0.2", "0.2.0"));
        assertFalse(Versions.newer("0.1.0", "0.2.0"));
        assertFalse(Versions.newer("v0.2.0", "0.2.0"));
        assertFalse(Versions.newer("0.2.0-beta", "0.2.0"));
    }

    static JSONObject release(String tag, String... assetNames) throws Exception {
        JSONObject r = new JSONObject().put("tag_name", tag).put("body", "Sans réseau, Coco garde tes photos.");
        for (String n : assetNames)
            r.append("assets", new JSONObject().put("name", n).put("browser_download_url", "https://github.com/x/releases/download/" + tag + "/" + n));
        return r;
    }

    @Test
    public void t15_aReleaseWithoutApkOffersNothing() throws Exception {
        assertNull(Versions.offer(release("v0.2.0", "notes.txt"), "0.1.0"));
        assertNull(Versions.offer(release("v0.2.0"), "0.1.0"));
        Versions.Offer o = Versions.offer(release("v0.2.0", "notes.txt", "animadex-0.2.0.apk"), "0.1.0");
        assertEquals("0.2.0", o.version);
        assertEquals("https://github.com/x/releases/download/v0.2.0/animadex-0.2.0.apk", o.apkUrl);
        assertEquals("Sans réseau, Coco garde tes photos.", o.notes);
        assertNull(Versions.offer(release("v0.1.0", "animadex-0.1.0.apk"), "0.1.0"));
    }
}
