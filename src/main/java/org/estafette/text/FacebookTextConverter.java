package org.estafette.text;

import java.text.Normalizer;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Convertit le HTML de l'éditeur en texte publiable sur Facebook.
 * <p>
 * Facebook n'accepte que du texte brut dans une publication : pas de HTML ni de Markdown.
 * On convertit donc :
 * <ul>
 *   <li>gras / italique → caractères Unicode « mathématiques » (𝗴𝗿𝗮𝘀, 𝘪𝘵𝘢𝘭𝘪𝘲𝘶𝘦) ;</li>
 *   <li>listes → « • » ou « 1. » ;</li>
 *   <li>liens → texte suivi de l'URL (Facebook rend les URL cliquables) ;</li>
 *   <li>pages mentionnées (« @ ») → leur nom ; ou un vrai tag {@code @[id]} si la fonctionnalité Meta « Page Mentioning »
 *       est accordée à l'app ({@code facebook.page-mentioning=true}) et que l'identifiant de la page est connu ;</li>
 *   <li>paragraphes / retours à la ligne → sauts de ligne.</li>
 * </ul>
 * Les lettres accentuées n'existent pas en version « mathématique » : elles sont décomposées
 * (e + accent combinant), ce qui s'affiche correctement sur la plupart des appareils.
 */
@Component
public class FacebookTextConverter {

    /** Limite de longueur d'une publication Facebook. */
    public static final int MAX_LENGTH = 63_206;

    private final boolean pageMentioning;

    /** Sans vrais tags : les pages mentionnées sont écrites en clair. */
    public FacebookTextConverter() {
        this(false);
    }

    @Autowired
    public FacebookTextConverter(@Value("${facebook.page-mentioning:false}") boolean pageMentioning) {
        this.pageMentioning = pageMentioning;
    }

    /** Vrais tags activés : sinon, il faut ajouter les tags à la main sur Facebook après publication. */
    public boolean isPageMentioning() {
        return pageMentioning;
    }

    public String convert(String html) {
        if (html == null || html.isBlank()) {
            return "";
        }
        Element body = Jsoup.parseBodyFragment(html).body();
        StringBuilder out = new StringBuilder();
        renderChildren(body, out, false, false);
        return out.toString()
            .replace("﻿", "")             // caractère invisible inséré par Quill en fin de mise en forme
            .replace("​", "")             // espace de largeur nulle
            .replace(' ', ' ')
            .replaceAll("[ \\t]+\\n", "\n")   // espaces en fin de ligne
            .replaceAll("\\n{3,}", "\n\n")    // au plus une ligne vide
            .strip();
    }

    private void renderChildren(Element parent, StringBuilder out, boolean bold, boolean italic) {
        var children = parent.childNodes();
        int ordered = 0;
        for (int i = 0; i < children.size(); i++) {
            Node node = children.get(i);
            if (node instanceof TextNode text) {
                if (text.isBlank() && (parent.nameIs("body") || parent.nameIs("ol") || parent.nameIs("ul"))) {
                    continue; // espaces d'indentation entre deux blocs
                }
                out.append(style(text.getWholeText().replaceAll("[\\r\\n]+", " "), bold, italic));
            } else if (node instanceof Element el) {
                if (el.nameIs("li")) {
                    ordered = isOrdered(el) ? ordered + 1 : 0;
                    out.append(isOrdered(el) ? ordered + ". " : "• ");
                    renderChildren(el, out, bold, italic);
                    out.append('\n');
                } else {
                    boolean lastChild = i == children.size() - 1;
                    renderElement(el, out, bold, italic, lastChild);
                }
            }
        }
    }

    private void renderElement(Element el, StringBuilder out, boolean bold, boolean italic, boolean lastChild) {
        switch (el.normalName()) {
            case "br" -> {
                // un <br> final dans un paragraphe (ex. <p><br></p> de l'éditeur) ne crée pas de ligne en plus
                if (!lastChild || !isBlock(el.parent())) {
                    out.append('\n');
                }
            }
            case "strong", "b" -> renderChildren(el, out, true, italic);
            case "em", "i" -> renderChildren(el, out, bold, true);
            case "a" -> {
                String href = el.attr("href").strip();
                String label = el.text().strip();
                renderChildren(el, out, bold, italic);
                if (!href.isEmpty() && !href.equals(label) && !href.equals("mailto:" + label)) {
                    out.append(" (").append(href.replaceFirst("^mailto:", "")).append(')');
                }
            }
            case "span" -> {
                if (el.hasClass("mention")) {
                    String pageId = el.attr("data-page-id");
                    out.append(pageMentioning && pageId.matches("\\d{5,25}")
                        ? "@[" + pageId + "]"
                        : style(Mentions.name(el), bold, italic));
                } else {
                    renderChildren(el, out, bold, italic);
                }
            }
            case "ol", "ul" -> {
                ensureNewLine(out);
                renderChildren(el, out, bold, italic);
            }
            case "p", "div", "h1", "h2", "h3" -> {
                renderChildren(el, out, bold, italic);
                out.append('\n');
            }
            default -> renderChildren(el, out, bold, italic);
        }
    }

    private static boolean isOrdered(Element li) {
        String type = li.attr("data-list");
        if (!type.isEmpty()) {
            return type.equals("ordered");          // format de l'éditeur Quill
        }
        return li.parent() != null && li.parent().nameIs("ol");
    }

    private static boolean isBlock(Element el) {
        return el != null && switch (el.normalName()) {
            case "p", "div", "li", "h1", "h2", "h3" -> true;
            default -> false;
        };
    }

    private static void ensureNewLine(StringBuilder out) {
        if (!out.isEmpty() && out.charAt(out.length() - 1) != '\n') {
            out.append('\n');
        }
    }

    // --- Gras / italique en Unicode (alphabet « Mathematical Sans-Serif ») ---

    static String style(String text, boolean bold, boolean italic) {
        if (!bold && !italic) {
            return text;
        }
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(decomposed.length() * 2);
        decomposed.codePoints().forEach(cp -> sb.appendCodePoint(styleCodePoint(cp, bold, italic)));
        return sb.toString();
    }

    private static int styleCodePoint(int cp, boolean bold, boolean italic) {
        int upper, lower;
        if (bold && italic) {
            upper = 0x1D63C; lower = 0x1D656;
        } else if (bold) {
            upper = 0x1D5D4; lower = 0x1D5EE;
        } else {
            upper = 0x1D608; lower = 0x1D622;
        }
        if (cp >= 'A' && cp <= 'Z') return upper + (cp - 'A');
        if (cp >= 'a' && cp <= 'z') return lower + (cp - 'a');
        if (bold && cp >= '0' && cp <= '9') return 0x1D7EC + (cp - '0');
        return cp;
    }
}
