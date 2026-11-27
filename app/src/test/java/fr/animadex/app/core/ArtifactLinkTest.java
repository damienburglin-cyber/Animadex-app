package fr.animadex.app.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ArtifactLinkTest {
    @Test
    public void t25_onlyAClaudeAiArtifactLinkIsKeptAnythingElseMeansNoLinkYet() throws Exception {
        assertEquals("https://claude.ai/artifact/abc-123", ArtifactLink.valid("https://claude.ai/artifact/abc-123"));
        assertEquals("https://claude.ai/code/artifact/0f3c_9a", ArtifactLink.valid("https://claude.ai/code/artifact/0f3c_9a"));
        assertEquals("https://claude.ai/artifact/abc", ArtifactLink.valid("  https://claude.ai/artifact/abc \n"));
        assertEquals("", ArtifactLink.valid(""));
        assertEquals("", ArtifactLink.valid(null));
        assertEquals("", ArtifactLink.valid("https://claude.ai/artifact/"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/artifact/abc/x"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/chat/abc"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/"));
        assertEquals("", ArtifactLink.valid("http://claude.ai/artifact/abc"));
        assertEquals("", ArtifactLink.valid("https://claude.ai:8443/artifact/abc"));
        assertEquals("", ArtifactLink.valid("https://claude.ai.evil.com/artifact/abc"));
        assertEquals("", ArtifactLink.valid("https://claude.ai@evil.com/artifact/abc"));
        assertEquals("", ArtifactLink.valid("https://evil.com/artifact/abc"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/artifact/abc?next=https://evil.com"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/artifact/abc#x"));
        assertEquals("", ArtifactLink.valid("https://claude.ai/artifact/a%2Fb"));
        assertEquals("", ArtifactLink.valid("javascript:alert(1)"));
    }
}
