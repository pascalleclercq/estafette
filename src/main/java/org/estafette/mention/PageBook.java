package org.estafette.mention;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Carnet des pages Facebook que l'on peut mentionner avec « @ » dans l'éditeur. */
@Service
public class PageBook {

    private static final Set<String> FACEBOOK_HOSTS = Set.of("facebook.com", "www.facebook.com", "m.facebook.com",
        "web.facebook.com", "fr-fr.facebook.com", "fb.com", "www.fb.com");

    private final MentionablePageRepository pages;

    public PageBook(MentionablePageRepository pages) {
        this.pages = pages;
    }

    public List<MentionablePage> all() {
        return pages.findAllByOrderByNameAsc();
    }

    public MentionablePage add(String name, String url, String pageId) {
        String n = checkName(name);
        if (pages.existsByNameIgnoreCase(n)) {
            throw conflict("« " + n + " » est déjà dans le carnet.");
        }
        return pages.save(new MentionablePage(n, normalizeUrl(url), checkPageId(pageId)));
    }

    public MentionablePage update(Long id, String name, String url, String pageId) {
        MentionablePage page = pages.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        String n = checkName(name);
        if (!n.equalsIgnoreCase(page.getName()) && pages.existsByNameIgnoreCase(n)) {
            throw conflict("« " + n + " » est déjà dans le carnet.");
        }
        page.setName(n);
        page.setUrl(normalizeUrl(url));
        page.setPageId(checkPageId(pageId));
        return pages.save(page);
    }

    /** Les publications qui la mentionnent gardent le nom (il est recopié dans le texte). */
    public void delete(Long id) {
        pages.deleteById(id);
    }

    private static String checkName(String name) {
        String n = name == null ? "" : name.strip().replaceAll("\\s+", " ");
        if (n.isEmpty()) {
            throw conflict("Indiquez le nom de la page.");
        }
        if (n.length() > 150 || n.contains("@")) {
            throw conflict("Nom invalide : 150 caractères au plus, sans « @ ».");
        }
        return n;
    }

    /**
     * Accepte « facebook.com/MairieDeLille », « https://m.facebook.com/… »… et renvoie
     * « https://www.facebook.com/MairieDeLille ». Seules les adresses Facebook sont acceptées.
     */
    static String normalizeUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String u = url.strip();
        if (!u.matches("(?i)^https?://.*")) {
            u = "https://" + u;
        }
        URI uri;
        try {
            uri = URI.create(u);
        } catch (IllegalArgumentException e) {
            throw conflict("Adresse invalide : copiez l'adresse de la page depuis Facebook (https://www.facebook.com/…).");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath() == null ? "" : uri.getRawPath().replaceAll("/+$", "");
        if (!FACEBOOK_HOSTS.contains(host) || path.isEmpty()) {
            throw conflict("Ce n'est pas l'adresse d'une page Facebook (attendu : https://www.facebook.com/NomDeLaPage).");
        }
        // profile.php?id=… : le paramètre fait partie de l'adresse ; les autres (?ref=…, ?locale=…) sont du bruit
        String query = uri.getRawQuery() != null && path.equals("/profile.php") ? "?" + uri.getRawQuery() : "";
        return "https://www.facebook.com" + path + query;
    }

    private static String checkPageId(String pageId) {
        if (pageId == null || pageId.isBlank()) {
            return null;
        }
        String id = pageId.strip();
        if (!id.matches("\\d{5,25}")) {
            throw conflict("L'identifiant de page est un nombre (ex. 100064512345678) : laissez vide si vous ne le connaissez pas.");
        }
        return id;
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
