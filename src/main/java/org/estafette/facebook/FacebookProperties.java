package org.estafette.facebook;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("facebook")
public record FacebookProperties(
    String pageId,
    String pageAccessToken,
    /** Page name shown in the preview (default: the organization's name). */
    String pageName,
    @DefaultValue("v23.0") String graphVersion,
    /** Graph API address (only change it for tests). */
    @DefaultValue("https://graph.facebook.com") String graphUrl,
    /** Meta app, for the "Se connecter avec Facebook" button (FACEBOOK_APP_ID / FACEBOOK_APP_SECRET variables). */
    String appId,
    String appSecret,
    /** Facebook Login for Business: login configuration ID (optional; otherwise explicit permissions). */
    String loginConfigId,
    /** Address of the Facebook login dialog (only change it for tests). */
    @DefaultValue("https://www.facebook.com") String dialogUrl) {

    /** Permissions requested when no Facebook Login for Business configuration is provided. */
    public static final String SCOPES = "pages_show_list,pages_read_engagement,pages_manage_posts";

    public boolean isOAuthConfigured() {
        return appId != null && !appId.isBlank() && appSecret != null && !appSecret.isBlank();
    }

    public boolean isConfigured() {
        return pageId != null && !pageId.isBlank()
            && pageAccessToken != null && !pageAccessToken.isBlank();
    }
}
