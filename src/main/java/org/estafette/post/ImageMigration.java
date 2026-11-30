package org.estafette.post;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Reprise des données créées avant la gestion de plusieurs images :
 * l'image unique (colonne {@code image_file}) devient la première image de la liste.
 */
@Component
class ImageMigration implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ImageMigration.class);

    private final PostRepository posts;

    ImageMigration(PostRepository posts) {
        this.posts = posts;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (Post post : posts.findByLegacyImageFileIsNotNull()) {
            if (!post.getImages().contains(post.getLegacyImageFile())) {
                post.getImages().addFirst(post.getLegacyImageFile());
            }
            post.setLegacyImageFile(null);
            posts.save(post);
            log.info("Publication n°{} : image reprise dans la nouvelle liste d'images", post.getId());
        }
    }
}
