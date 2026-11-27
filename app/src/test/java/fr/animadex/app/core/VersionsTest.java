package fr.animadex.app.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VersionsTest {
    @Test
    public void t13_aStrictlyNewerVersionIsOffered() {
        assertTrue(Versions.newer("0.10.0", "0.9.0"));
        assertTrue(Versions.newer("v0.2.0", "0.1.0"));
        assertTrue(Versions.newer("0.2.1", "0.2"));
    }

    @Test
    public void t14_anEqualOrOlderVersionIsNeverOffered() {
        assertFalse(Versions.newer("0.2", "0.2.0"));
        assertFalse(Versions.newer("0.1.0", "0.2.0"));
        assertFalse(Versions.newer("v0.2.0", "0.2.0"));
        assertFalse(Versions.newer("0.2.0-beta", "0.2.0"));
    }
}
