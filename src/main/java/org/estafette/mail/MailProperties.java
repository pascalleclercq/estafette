package org.estafette.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Email notifications ({@code estafette.mail.*}). The SMTP server itself is configured
 * with Spring Boot's standard properties ({@code spring.mail.host}, {@code port}, {@code username}…).
 *
 * @param from   sender address (default: {@code spring.mail.username})
 * @param appUrl Estafette's public address, for links in emails
 * @param async  send in the background (disabled in tests)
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
