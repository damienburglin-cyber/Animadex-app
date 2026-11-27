package fr.animadex.app.core;

import java.util.regex.Pattern;

/* The artifact link the shell opens (BR-1), given at build time (-PartifactUrl). Only a claude.ai artifact link is
   kept: https://claude.ai/artifact/<id> or https://claude.ai/code/artifact/<id>, nothing after the id. Anything else
   gives "", the same as no link yet: the waiting screen, no page loaded. */
public final class ArtifactLink {
    private static final Pattern LINK = Pattern.compile("https://claude\\.ai/(code/)?artifact/[A-Za-z0-9_-]+");

    private ArtifactLink() { }

    public static String valid(String url) {
        if (url == null) return "";
        String u = url.trim();
        return LINK.matcher(u).matches() ? u : "";
    }
}
