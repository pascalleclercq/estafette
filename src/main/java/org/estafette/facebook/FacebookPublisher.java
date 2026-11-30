package org.estafette.facebook;

import java.util.List;

import org.estafette.image.ImageData;

public interface FacebookPublisher {

    /**
     * Publie sur la page Facebook.
     *
     * @param message texte de la publication (texte brut)
     * @param images  images jointes, dans l'ordre (liste vide : texte seul)
     * @return identifiant de la publication créée par Facebook
     * @throws PublishException si Facebook refuse la publication
     */
    String publish(String message, List<ImageData> images);

    /** {@code true} si les publications partent réellement sur Facebook. */
    boolean isLive();
}
