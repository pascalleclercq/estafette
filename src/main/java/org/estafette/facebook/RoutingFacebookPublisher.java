package org.estafette.facebook;

import java.util.List;

import org.estafette.image.ImageData;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Publishes to the current Page ({@link FacebookSettings}) or, when there is none, in simulation mode.
 * Settings are read again for each post: connecting or disconnecting a Page
 * from the interface takes effect immediately, without a restart.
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
        if (current.isTokenUnreadable()) { // never a simulated "success": the Page is supposed to be connected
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
            log.info("Facebook publishing ACTIVE on Page {} \"{}\", {} (Graph API {})",
                current.pageId(), current.pageName(), current.source().getLabel(), props.graphVersion());
        } else {
            log.warn("No Facebook Page connected: SIMULATION mode, nothing will be published. "
                + "Connect a Page from the Facebook menu (administrator).");
        }
    }
}
