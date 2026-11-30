package org.estafette.post;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Vérifie chaque minute s'il y a des publications programmées à envoyer.
 * Le premier passage a lieu au démarrage : rattrape ce qui était prévu pendant un arrêt.
 */
@Configuration
@EnableScheduling
// désactivé aussi pendant une copie de base (estafette.copy-from.url) : aucune publication ne doit partir à ce moment-là
@ConditionalOnExpression("${app.scheduler.enabled:true} and '${estafette.copy-from.url:}'.isBlank()")
public class PublishScheduler {

    private static final Logger log = LoggerFactory.getLogger(PublishScheduler.class);

    private final PostService service;

    public PublishScheduler(PostService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.scheduler.interval:PT1M}", initialDelayString = "PT5S")
    void run() {
        try {
            service.publishDue(Instant.now());
        } catch (RuntimeException e) {
            log.error("Erreur pendant la publication des posts programmés", e);
        }
    }
}
