package org.estafette.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FacebookTextConverterTest {

    private final FacebookTextConverter converter = new FacebookTextConverter();
    private final HtmlSanitizer sanitizer = new HtmlSanitizer();

    private String convert(String html) {
        return converter.convert(sanitizer.sanitize(html));
    }

    @Test
    void paragraphsBecomeLinesAndEmptyParagraphsBlankLines() {
        assertThat(convert("<p>Bonjour</p><p>à tous</p><p><br></p><p>Fin</p>"))
            .isEqualTo("Bonjour\nà tous\n\nFin");
    }

    @Test
    void boldAndItalicUseUnicodeCharacters() {
        assertThat(convert("<p><strong>Gala 2026</strong> <em>ce soir</em></p>"))
            .isEqualTo("𝗚𝗮𝗹𝗮 𝟮𝟬𝟮𝟲 𝘤𝘦 𝘴𝘰𝘪𝘳");
    }

    @Test
    void accentedLettersInBoldKeepTheirAccent() {
        String bold = convert("<p><strong>été</strong></p>");
        // e gras + accent aigu combinant, t gras, e gras + accent aigu combinant
        assertThat(bold).isEqualTo("𝗲́𝘁𝗲́");
    }

    @Test
    void quillListsBecomeBulletsAndNumbers() {
        String html = "<ol><li data-list=\"bullet\"><span class=\"ql-ui\"></span>Buvette</li>"
            + "<li data-list=\"bullet\">Tombola</li></ol>"
            + "<ol><li data-list=\"ordered\">Un</li><li data-list=\"ordered\">Deux</li></ol>";
        assertThat(convert("<p>Au programme :</p>" + html))
            .isEqualTo("Au programme :\n• Buvette\n• Tombola\n1. Un\n2. Deux");
    }

    @Test
    void linksShowTheirUrl() {
        assertThat(convert("<p>Inscriptions <a href=\"https://asso.fr/inscription\">ici</a></p>"))
            .isEqualTo("Inscriptions ici (https://asso.fr/inscription)");
        assertThat(convert("<p><a href=\"https://asso.fr\">https://asso.fr</a></p>"))
            .isEqualTo("https://asso.fr");
    }

    @Test
    void scriptsAreRemovedAndEntitiesDecoded() {
        assertThat(convert("<p>Tom &amp; Jerry&nbsp;!</p><script>alert(1)</script><img src=x onerror=alert(1)>"))
            .isEqualTo("Tom & Jerry !");
        assertThat(sanitizer.sanitize("<p onclick=\"x()\">a</p><a href=\"javascript:alert(1)\">b</a>"))
            .isEqualTo("<p>a</p><a>b</a>");
    }

    @Test
    void invisibleCharactersFromTheEditorAreRemoved() {
        // Quill laisse un U+FEFF quand on désactive le gras/l'italique en fin de ligne
        assertThat(convert("<p><em>places limitées.﻿</em></p><p>a​b</p>"))
            .isEqualTo(FacebookTextConverter.style("places limitées.", false, true) + "\nab");
    }

    @Test
    void emojisAreKept() {
        assertThat(convert("<p>🎉 Fête !</p>")).isEqualTo("🎉 Fête !");
    }

    // --- Mentions de pages (« @ ») ---

    /** Ce que produit l'éditeur Quill pour une mention (avec ses caractères de garde invisibles). */
    private static final String QUILL_MENTION = "<p>Merci à <span class=\"mention\" data-name=\"Mairie de Lille\" "
        + "data-url=\"https://www.facebook.com/MairieDeLille\" data-page-id=\"100064512345678\">﻿<span contenteditable=\"false\">"
        + "Mairie de Lille</span>﻿</span> !</p>";

    @Test
    void mentionIsCleanedAndPublishedAsPlainNameByDefault() {
        String clean = sanitizer.sanitize(QUILL_MENTION);
        assertThat(clean).isEqualTo("<p>Merci à <span class=\"mention\" data-name=\"Mairie de Lille\" "
            + "data-url=\"https://www.facebook.com/MairieDeLille\" data-page-id=\"100064512345678\">Mairie de Lille</span> !</p>");
        assertThat(converter.convert(clean)).isEqualTo("Merci à Mairie de Lille !");
        assertThat(Mentions.in(clean)).containsExactly(
            new Mentions.Mention("Mairie de Lille", "https://www.facebook.com/MairieDeLille", "100064512345678"));
    }

    @Test
    void withPageMentioningTheMentionBecomesARealTagWhenTheIdIsKnown() {
        FacebookTextConverter tagging = new FacebookTextConverter(true);
        assertThat(tagging.convert(sanitizer.sanitize(QUILL_MENTION))).isEqualTo("Merci à @[100064512345678] !");
        // sans identifiant : le nom, en clair
        assertThat(tagging.convert(sanitizer.sanitize("<p><span class=\"mention\" data-name=\"ADAV\">ADAV</span></p>")))
            .isEqualTo("ADAV");
    }

    @Test
    void mentionInBoldIsBold() {
        assertThat(convert("<p><strong><span class=\"mention\" data-name=\"ADAV\">ADAV</span></strong></p>"))
            .isEqualTo("𝗔𝗗𝗔𝗩");
    }

    @Test
    void mentionAttributesAreChecked() {
        String clean = sanitizer.sanitize("<p><span class=\"mention evil\" data-name=\"X\" data-url=\"javascript:alert(1)\" "
            + "data-page-id=\"12 OR 1\" onclick=\"alert(1)\">X</span><span style=\"color:red\">rouge</span></p>");
        assertThat(clean).isEqualTo("<p><span class=\"mention\" data-name=\"X\">X</span>rouge</p>");
        assertThat(Mentions.in(clean)).containsExactly(new Mentions.Mention("X", null, null));
    }

    @Test
    void mentionsAreListedOnceInTextOrder() {
        String html = "<p><span class=\"mention\" data-name=\"B\">B</span> <span class=\"mention\" data-name=\"A\">A</span> "
            + "<span class=\"mention\" data-name=\"B\">B</span></p>";
        assertThat(Mentions.in(html)).extracting(Mentions.Mention::name).containsExactly("B", "A");
    }
}
