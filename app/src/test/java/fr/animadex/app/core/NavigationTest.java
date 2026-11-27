package fr.animadex.app.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NavigationTest {
    @Test
    public void t23_theMainFrameStaysOnClaudeAiEverythingElseGoesToTheBrowser() throws Exception {
        assertTrue(Navigation.staysInApp("https://claude.ai/artifact/abc"));
        assertTrue(Navigation.staysInApp("https://claude.ai/login?returnTo=%2Fartifact%2Fabc"));
        assertTrue(Navigation.staysInApp("https://Claude.AI/"));
        assertFalse(Navigation.staysInApp("https://fr.wikipedia.org/wiki/M%C3%A9sange_charbonni%C3%A8re"));
        assertFalse(Navigation.staysInApp("https://claude.ai.evil.com/"));
        assertFalse(Navigation.staysInApp("https://evil.com/?https://claude.ai/"));
        assertFalse(Navigation.staysInApp("https://claude.ai@evil.com/"));
        assertFalse(Navigation.staysInApp("http://claude.ai/"));
        assertFalse(Navigation.staysInApp("https://claude.ai:8443/"));
        assertFalse(Navigation.staysInApp("intent://scan/#Intent;end"));
        assertFalse(Navigation.staysInApp(null));
    }
}
