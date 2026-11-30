package org.estafette.text;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Pages mentionnées (« @ ») dans le HTML d'une publication. */
public final class Mentions {

    /** Une page mentionnée ; {@code url} et {@code pageId} peuvent être nuls. */
    public record Mention(String name, String url, String pageId) {
    }

    private Mentions() {
    }

    /** Dans l'ordre du texte, sans doublon. */
    public static List<Mention> in(String html) {
        if (html == null || html.isBlank()) {
            return List.of();
        }
        Map<String, Mention> found = new LinkedHashMap<>();
        for (Element span : Jsoup.parseBodyFragment(html).body().select("span.mention")) {
            String name = name(span);
            if (!name.isEmpty()) {
                found.putIfAbsent(name.toLowerCase(), new Mention(name,
                    isFacebookUrl(span.attr("data-url")) ? span.attr("data-url") : null,
                    span.attr("data-page-id").matches("\\d{5,25}") ? span.attr("data-page-id") : null));
            }
        }
        return List.copyOf(found.values());
    }

    static String name(Element span) {
        String name = span.hasAttr("data-name") ? span.attr("data-name") : span.text();
        return name.replace("﻿", "").replace("​", "").replace("@", "").strip().replaceAll("\\s+", " ");
    }

    static boolean isFacebookUrl(String url) {
        return url != null && url.matches("https://www\\.facebook\\.com/[^\\s\"'<>]+");
    }
}
