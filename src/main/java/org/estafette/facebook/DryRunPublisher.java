package org.estafette.facebook;

import java.util.List;
import java.util.UUID;

import org.estafette.image.ImageData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Utilisé tant qu'aucune page Facebook n'est connectée : journalise au lieu de publier. */
public class DryRunPublisher implements FacebookPublisher {

    private static final Logger log = LoggerFactory.getLogger(DryRunPublisher.class);

    @Override
    public String publish(String message, List<ImageData> images) {
        String withImages = images.isEmpty() ? ""
            : " avec " + images.size() + " image(s) " + images.stream().map(ImageData::name).toList();
        log.info("[SIMULATION] Publication Facebook{} :\n{}", withImages, message);
        return "simulation-" + UUID.randomUUID();
    }

    @Override
    public boolean isLive() {
        return false;
    }
}
