package org.estafette.web;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.Principal;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.estafette.facebook.FacebookProperties;
import org.estafette.facebook.FacebookSettings;
import org.estafette.facebook.GraphApiClient;
import org.estafette.facebook.GraphApiClient.Page;
import org.estafette.facebook.PublishException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import jakarta.servlet.http.HttpSession;

/**
 * Assistant « Connecter Facebook » (administrateurs, sous /admin/**).
 * <ol>
 *   <li>l'admin colle l'ID et la clé secrète de l'app Meta + un jeton utilisateur court (Explorateur Graph API) ;</li>
 *   <li>Estafette l'échange contre un jeton longue durée et liste les pages gérées ;</li>
 *   <li>l'admin choisit la page : son jeton de Page (sans expiration) est enregistré.</li>
 * </ol>
 * La clé secrète n'est utilisée que pour l'échange et n'est jamais enregistrée. Entre les étapes 2 et 3,
 * les pages (avec leurs jetons) restent en session côté serveur : aucun jeton n'est envoyé au navigateur.
 * <p>
 * Plus simple, si l'app Meta est configurée ({@code FACEBOOK_APP_ID} / {@code FACEBOOK_APP_SECRET}) : le bouton
 * « Se connecter avec Facebook » remplace l'étape 1 (connexion OAuth, avec un {@code state} anti-falsification).
 */
@Controller
@RequestMapping("/admin/facebook")
public class FacebookConnectController {

    private static final String PAGES = "facebookPages";
    private static final String STATE = "facebookOAuthState";
    static final String CALLBACK = "/admin/facebook/oauth/callback";

    private final FacebookSettings settings;
    private final GraphApiClient graph;
    private final FacebookProperties props;
    private final SecureRandom random = new SecureRandom();

    public FacebookConnectController(FacebookSettings settings, GraphApiClient graph, FacebookProperties props) {
        this.settings = settings;
        this.graph = graph;
        this.props = props;
    }

    @GetMapping
    String page(HttpSession session, Model model) {
        model.addAttribute("fb", settings.current());
        model.addAttribute("pages", session.getAttribute(PAGES));
        model.addAttribute("oauth", props.isOAuthConfigured());
        model.addAttribute("callbackUrl", callbackUrl());
        return "admin/facebook";
    }

    // --- Méthode manuelle (Explorateur de la Graph API) ---

    @PostMapping("/pages")
    String findPages(@RequestParam String appId, @RequestParam String appSecret, @RequestParam String userToken,
                     HttpSession session, RedirectAttributes flash) {
        loadPages(appId.strip(), appSecret.strip(), userToken.strip(), session, flash);
        return "redirect:/admin/facebook";
    }

    // --- Bouton « Se connecter avec Facebook » (OAuth) ---

    @GetMapping("/oauth/start")
    String start(HttpSession session, RedirectAttributes flash) {
        if (!props.isOAuthConfigured()) {
            flash.addFlashAttribute("error", "Connexion Facebook non configurée (FACEBOOK_APP_ID / FACEBOOK_APP_SECRET).");
            return "redirect:/admin/facebook";
        }
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        session.setAttribute(STATE, state);
        // valeurs passées en variables : encodage strict (« redirect_uri » entièrement encodée, comme l'attend Facebook)
        UriComponentsBuilder dialog = UriComponentsBuilder.fromUriString(props.dialogUrl())
            .path("/" + props.graphVersion() + "/dialog/oauth")
            .queryParam("client_id", "{clientId}")
            .queryParam("redirect_uri", "{redirectUri}")
            .queryParam("state", "{state}")
            .queryParam("response_type", "code");
        boolean business = props.loginConfigId() != null && !props.loginConfigId().isBlank();
        dialog.queryParam(business ? "config_id" : "scope", "{access}");   // Facebook Login for Business : config_id
        return "redirect:" + dialog.encode().buildAndExpand(Map.of(
            "clientId", props.appId(), "redirectUri", callbackUrl(), "state", state,
            "access", business ? props.loginConfigId() : FacebookProperties.SCOPES)).toUriString();
    }

    @GetMapping("/oauth/callback")
    String callback(@RequestParam(required = false) String code, @RequestParam(required = false) String state,
                    @RequestParam(required = false) String error,
                    @RequestParam(name = "error_description", required = false) String errorDescription,
                    HttpSession session, RedirectAttributes flash) {
        Object expected = session.getAttribute(STATE);
        session.removeAttribute(STATE);
        if (error != null) {
            flash.addFlashAttribute("error", "Connexion Facebook annulée ou refusée"
                + (errorDescription != null ? " : " + errorDescription : "."));
        } else if (expected == null || state == null || !MessageDigest.isEqual(
                expected.toString().getBytes(StandardCharsets.UTF_8), state.getBytes(StandardCharsets.UTF_8))) {
            flash.addFlashAttribute("error", "Retour de Facebook invalide ou expiré : recommencez.");
        } else if (code == null || code.isBlank()) {
            flash.addFlashAttribute("error", "Facebook n'a pas renvoyé d'autorisation : recommencez.");
        } else {
            try {
                String shortLived = graph.exchangeCode(props.appId(), props.appSecret(), callbackUrl(), code);
                loadPages(props.appId(), props.appSecret(), shortLived, session, flash);
            } catch (PublishException e) {
                flash.addFlashAttribute("error", e.getMessage());
            }
        }
        return "redirect:/admin/facebook";
    }

    /** Adresse de retour, telle que vue par le navigateur (https derrière le proxy de l'hébergeur). */
    private static String callbackUrl() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().path(CALLBACK).toUriString();
    }

    /** Jeton utilisateur court, puis jeton longue durée, puis pages (gardées en session, côté serveur). */
    private void loadPages(String appId, String appSecret, String userToken, HttpSession session, RedirectAttributes flash) {
        try {
            String longLived = graph.exchangeForLongLivedToken(appId, appSecret, userToken);
            List<Page> pages = graph.pages(longLived);
            if (pages.isEmpty()) {
                flash.addFlashAttribute("error", "Aucune page trouvée. Dans la fenêtre Facebook, cochez bien la page "
                    + "de l'association, et vérifiez la permission pages_show_list.");
                return;
            }
            session.setAttribute(PAGES, pages);
        } catch (PublishException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
    }

    @PostMapping("/connect")
    String connect(@RequestParam String pageId, Principal principal, HttpSession session, RedirectAttributes flash) {
        @SuppressWarnings("unchecked")
        List<Page> pages = (List<Page>) session.getAttribute(PAGES);
        Page page = pages == null ? null : pages.stream().filter(p -> p.id().equals(pageId)).findFirst().orElse(null);
        if (page == null) {
            flash.addFlashAttribute("error", "Session expirée : recommencez la recherche des pages.");
            return "redirect:/admin/facebook";
        }
        if (!page.canPublish()) {
            flash.addFlashAttribute("error", "Votre rôle sur la page « " + page.name() + " » ne permet pas d'y publier.");
            return "redirect:/admin/facebook";
        }
        try {
            graph.pageName(page.id(), page.accessToken()); // le jeton fonctionne-t-il vraiment ?
        } catch (PublishException e) {
            flash.addFlashAttribute("error", "Le jeton de cette page ne fonctionne pas : " + e.getMessage());
            return "redirect:/admin/facebook";
        }
        settings.connect(page, principal.getName());
        session.removeAttribute(PAGES);
        flash.addFlashAttribute("success", "Page « " + page.name() + " » connectée : les publications validées partiront désormais sur Facebook.");
        return "redirect:/admin/facebook";
    }

    @PostMapping("/cancel")
    String cancel(HttpSession session) {
        session.removeAttribute(PAGES);
        return "redirect:/admin/facebook";
    }

    @PostMapping("/test")
    String test(RedirectAttributes flash) {
        FacebookSettings.Current fb = settings.current();
        if (!fb.isConfigured()) {
            flash.addFlashAttribute("error", "Aucune page connectée.");
            return "redirect:/admin/facebook";
        }
        if (fb.isTokenUnreadable()) {
            flash.addFlashAttribute("error", "Le jeton de la page est illisible (clé de chiffrement changée ou perdue) : reconnectez la page.");
            return "redirect:/admin/facebook";
        }
        try {
            String name = graph.pageName(fb.pageId(), fb.token());
            flash.addFlashAttribute("success", "Connexion OK : Estafette accède bien à la page « " + name + " ».");
        } catch (PublishException e) {
            flash.addFlashAttribute("error", e.getMessage() + " — reconnectez la page.");
        }
        return "redirect:/admin/facebook";
    }

    @PostMapping("/disconnect")
    String disconnect(RedirectAttributes flash) {
        settings.disconnect();
        FacebookSettings.Current fb = settings.current();
        flash.addFlashAttribute("success", fb.isConfigured()
            ? "Page déconnectée. Attention : une page reste définie dans la configuration, c'est elle qui sera utilisée."
            : "Page déconnectée : Estafette repasse en mode simulation.");
        return "redirect:/admin/facebook";
    }
}
