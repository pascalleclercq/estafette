package org.estafette.facebook;

import java.util.List;

import org.estafette.image.ImageData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Publie sur la page en vigueur ({@link FacebookSettings}) ou, faute de page, en simulation.
 * Les réglages sont relus à chaque publication : connecter ou déconnecter une page
 * depuis l'interface prend effet immédiatement, sans redémarrage.
 */
@Component
public class RoutingFacebookPublisher implements FacebookPublisher {

    private static final Logger log = LoggerFactory.getLogger(RoutingFacebookPublisher.class);

    private final FacebookSettings settings;
    private final GraphApiClient graph;
    private final FacebookProperties props;
    private final DryRunPublisher dryRun = new DryRunPublisher();

    public RoutingFacebookPublisher(FacebookSettings settings, GraphApiClient graph, FacebookProperties props) {
        this.settings = settings;
        this.graph = graph;
        this.props = props;
    }

    @Override
    public String publish(String message, List<ImageData> images) {
        FacebookSettings.Current current = settings.current();
        if (!current.isConfigured()) {
            return dryRun.publish(message, images);
        }
        if (current.isTokenUnreadable()) { // surtout pas de « succès » en simulation : la page est censée être connectée
            throw new PublishException("Le jeton de la page Facebook est illisible (clé de chiffrement changée ou perdue). "
                + "Reconnectez la page depuis le menu Facebook, puis réessayez.");
        }
        return graph.publish(current.pageId(), current.token(), message, images);
    }

    @Override
    public boolean isLive() {
        return settings.current().isConfigured();
    }

    @EventListener(ApplicationReadyEvent.class)
    void logMode() {
        FacebookSettings.Current current = settings.current();
        if (current.isConfigured()) {
            log.info("Publication Facebook ACTIVE sur la page {} « {} », {} (Graph API {})",
                current.pageId(), current.pageName(), current.source().getLabel(), props.graphVersion());
        } else {
            log.warn("Aucune page Facebook connectée : mode SIMULATION, rien ne sera publié. "
                + "Connectez une page depuis le menu Facebook (administrateur).");
        }
    }
}
