package org.estafette.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Notifications par e-mail ({@code estafette.mail.*}). Le serveur SMTP lui-même se configure
 * avec les propriétés standard de Spring Boot ({@code spring.mail.host}, {@code port}, {@code username}…).
 *
 * @param from   adresse d'expédition (par défaut : {@code spring.mail.username})
 * @param appUrl adresse publique d'Estafette, pour les liens dans les e-mails
 * @param async  envoi en arrière-plan (désactivé dans les tests)
 */
@ConfigurationProperties("estafette.mail")
public record MailProperties(
    String from,
    @DefaultValue("http://localhost:8080") String appUrl,
    @DefaultValue("true") boolean async) {

    public String link(String path) {
        return appUrl.replaceAll("/+$", "") + path;
    }
}
