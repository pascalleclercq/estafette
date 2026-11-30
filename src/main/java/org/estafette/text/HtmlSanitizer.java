package org.estafette.text;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Component;

/**
 * Nettoie le HTML produit par l'éditeur : seules les balises que l'on sait convertir
 * en texte Facebook sont conservées (protège aussi contre l'injection de scripts).
 * <p>
 * Mention d'une page du carnet : {@code <span class="mention" data-name="…" data-url="…" data-page-id="…">Nom</span>}.
 */
@Component
public class HtmlSanitizer {

    private static final Safelist SAFELIST = Safelist.none()
        .addTags("p", "br", "strong", "b", "em", "i", "ol", "ul", "li", "a", "span")
        .addAttributes("li", "data-list")
        .addAttributes("a", "href")
        .addAttributes("span", "class", "data-mention", "data-name", "data-url", "data-page-id")
        .addProtocols("a", "href", "http", "https", "mailto");

    private static final Document.OutputSettings OUTPUT = new Document.OutputSettings().prettyPrint(false);

    public String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Document clean = new Cleaner(SAFELIST).clean(Jsoup.parseBodyFragment(html));
        clean.outputSettings(OUTPUT);
        // d'abord les <span> intérieurs (l'éditeur en place un dans chaque mention), puis les mentions
        for (Element span : clean.body().select("span").reversed()) {
            if (span.hasClass("mention")) {
                cleanMention(span);
            } else {
                span.unwrap();
            }
        }
        return clean.body().html();
    }

    private static void cleanMention(Element span) {
        String name = Mentions.name(span);
        if (name.isEmpty()) {
            span.remove();
            return;
        }
        span.attr("class", "mention").attr("data-name", name).text(name);
        span.attributes().remove("data-mention");
        if (!Mentions.isFacebookUrl(span.attr("data-url"))) {
            span.removeAttr("data-url");
        }
        if (!span.attr("data-page-id").matches("\\d{5,25}")) {
            span.removeAttr("data-page-id");
        }
    }
}
