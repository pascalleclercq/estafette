package org.estafette.text;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Pages mentioned ("@") in a post's HTML. */
public final class Mentions {

    /** A mentioned Page; {@code url} and {@code pageId} may be null. */
    public record Mention(String name, String url, String pageId) {
    }

    private Mentions() {
    }

    /** In text order, without duplicates. */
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
