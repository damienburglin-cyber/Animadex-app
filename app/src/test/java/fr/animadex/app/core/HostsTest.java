package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class HostsTest {
    @Test
    public void t1_acceptsTheEightBridgeHostsInHttpsWhateverTheCase() throws Exception {
        String[] urls = {
            "https://api.inaturalist.org/v1/taxa?q=Parus%20major",
            "https://API.iNaturalist.org/v1/taxa",
            "https://inaturalist-open-data.s3.amazonaws.com/photos/123/medium.jpg",
            "https://static.inaturalist.org/photos/1/small.jpg",
            "https://fr.wikipedia.org/wiki/M%C3%A9sange",
            "https://www.wikidata.org/w/api.php",
            "https://commons.wikimedia.org/w/api.php",
            "https://upload.wikimedia.org/wikipedia/commons/a/a1/x.jpg",
            "https://nominatim.openstreetmap.org/reverse?lat=48.08&lon=7.36",
            "https://fr.wikipedia.org:443/wiki/X",
        };
        for (String u : urls) assertNull(u, Hosts.check(u));
    }

    @Test
    public void t2_refusesLookalikesUserInfoAndOtherPorts() throws Exception {
        String[] urls = {
            "https://x.api.inaturalist.org/v1/taxa",
            "https://api.inaturalist.org.evil.com/v1/taxa",
            "https://api.inaturalist.org@evil.com/",
            "https://fr.wikipedia.org:8443/",
            "https://example.org/",
        };
        for (String u : urls) assertEquals(u, "host_not_allowed", Hosts.check(u));
    }
}
