package org.estafette.facebook;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Where to find the Facebook Page to use, in order of priority:
 * <ol>
 *   <li>the Page connected from the interface ("Connecter Facebook");</li>
 *   <li>the configuration ({@code facebook.page-id} / {@code facebook.page-access-token});</li>
 *   <li>otherwise: none, the application runs in simulation mode.</li>
 * </ol>
 * The token of a Page connected from the interface is stored encrypted ({@link TokenCipher}).
 */
@Service
public class FacebookSettings {

    public enum Source {
        INTERFACE("connectée depuis Estafette"),
        CONFIGURATION("définie dans la configuration (fichier ou variables d'environnement)"),
        NONE("aucune page connectée");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    /** Current settings. The token is deliberately not exposed by {@link #toString()}. */
    public record Current(Source source, String pageId, String pageName, String token,
                          Instant connectedAt, String connectedBy) {
        public boolean isConfigured() {
            return source != Source.NONE;
        }

        /** A Page is connected but its token cannot be decrypted (key changed or lost). */
        public boolean isTokenUnreadable() {
            return isConfigured() && (token == null || token.isBlank());
        }

        @Override
        public String toString() {
            return "Facebook[" + source + ", page " + pageId + "]";
        }
    }

    private static final Logger log = LoggerFactory.getLogger(FacebookSettings.class);

    private final FacebookConnectionRepository connections;
    private final FacebookProperties props;
    private final TokenCipher cipher;

    public FacebookSettings(FacebookConnectionRepository connections, FacebookProperties props, TokenCipher cipher) {
        this.connections = connections;
        this.props = props;
        this.cipher = cipher;
    }

    public Current current() {
        return connections.findById(FacebookConnection.SINGLETON_ID)
            .map(c -> new Current(Source.INTERFACE, c.getPageId(), c.getPageName(), cipher.decrypt(c.getPageAccessToken()),
                c.getConnectedAt(), c.getConnectedBy()))
            .orElseGet(() -> props.isConfigured()
                ? new Current(Source.CONFIGURATION, props.pageId(), props.pageName(), props.pageAccessToken(), null, null)
                : new Current(Source.NONE, null, props.pageName(), null, null, null));
    }

    public void connect(GraphApiClient.Page page, String connectedBy) {
        String encrypted = cipher.encrypt(page.accessToken());
        if (encrypted.length() > FacebookConnection.TOKEN_COLUMN_LENGTH) {
            throw new PublishException("Jeton Facebook inhabituellement long : impossible de l'enregistrer.");
        }
        connections.save(new FacebookConnection(page.id(), page.name(), encrypted, connectedBy));
    }

    /** Earlier version: the token was stored in plain text. It is encrypted at startup. */
    @EventListener(ApplicationReadyEvent.class)
    void encryptLegacyToken() {
        connections.findById(FacebookConnection.SINGLETON_ID)
            .filter(c -> !TokenCipher.isEncrypted(c.getPageAccessToken()))
            .ifPresent(c -> {
                c.setPageAccessToken(cipher.encrypt(c.getPageAccessToken()));
                connections.save(c);
                log.info("Token of Facebook Page \"{}\" encrypted in the database.", c.getPageName());
            });
    }

    public void disconnect() {
        connections.deleteById(FacebookConnection.SINGLETON_ID);
    }
}
