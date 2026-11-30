package org.estafette.facebook;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("facebook")
public record FacebookProperties(
    String pageId,
    String pageAccessToken,
    /** Nom de la page affiché dans l'aperçu (par défaut : nom de l'organisation). */
    String pageName,
    @DefaultValue("v23.0") String graphVersion,
    /** Adresse de la Graph API (à ne changer que pour des tests). */
    @DefaultValue("https://graph.facebook.com") String graphUrl,
    /** App Meta, pour le bouton « Se connecter avec Facebook » (variables FACEBOOK_APP_ID / FACEBOOK_APP_SECRET). */
    String appId,
    String appSecret,
    /** Facebook Login for Business : ID de la configuration de connexion (facultatif ; sinon permissions explicites). */
    String loginConfigId,
    /** Adresse de la fenêtre de connexion Facebook (à ne changer que pour des tests). */
    @DefaultValue("https://www.facebook.com") String dialogUrl) {

    /** Permissions demandées quand aucune configuration Facebook Login for Business n'est fournie. */
    public static final String SCOPES = "pages_show_list,pages_read_engagement,pages_manage_posts";

    public boolean isOAuthConfigured() {
        return appId != null && !appId.isBlank() && appSecret != null && !appSecret.isBlank();
    }

    public boolean isConfigured() {
        return pageId != null && !pageId.isBlank()
            && pageAccessToken != null && !pageAccessToken.isBlank();
    }
}
