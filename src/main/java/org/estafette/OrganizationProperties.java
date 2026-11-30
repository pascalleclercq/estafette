package org.estafette;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The organization using this Estafette instance (name, website, logo).
 * Nothing specific to an organization is hard-coded: everything goes through
 * {@code estafette.organization.*} (see {@code config/application.yml.exemple}).
 */
@ConfigurationProperties("estafette.organization")
public record OrganizationProperties(
    @DefaultValue("Mon association") String name,
    String url,
    /** URL of a square logo (optional), shown in the header and in the Facebook preview. */
    String logoUrl) {

    public String initial() {
        return name.isBlank() ? "?" : name.substring(0, 1).toUpperCase();
    }

    public boolean hasLogo() {
        return logoUrl != null && !logoUrl.isBlank();
    }
}
