package org.estafette.post;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Checks every minute for scheduled posts to send.
 * The first run happens at startup: it catches up with what was due while the application was stopped.
 */
@Configuration
@EnableScheduling
// also disabled during a database copy (estafette.copy-from.url): no post must go out at that time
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
            log.error("Error while publishing scheduled posts", e);
        }
    }
}
