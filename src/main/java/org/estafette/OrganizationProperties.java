package org.estafette;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * L'organisation qui utilise cette instance d'Estafette (nom, site, logo).
 * Rien de spécifique à une association n'est codé en dur : tout passe par
 * {@code estafette.organization.*} (voir {@code config/application.properties}).
 */
@ConfigurationProperties("estafette.organization")
public record OrganizationProperties(
    @DefaultValue("Mon association") String name,
    String url,
    /** URL d'un logo carré (facultatif), affiché dans l'en-tête et l'aperçu Facebook. */
    String logoUrl) {

    public String initial() {
        return name.isBlank() ? "?" : name.substring(0, 1).toUpperCase();
    }

    public boolean hasLogo() {
        return logoUrl != null && !logoUrl.isBlank();
    }
}
