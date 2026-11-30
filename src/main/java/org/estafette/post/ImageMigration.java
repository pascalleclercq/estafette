package org.estafette.post;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Migration of data created before multiple images were supported:
 * the single image ({@code image_file} column) becomes the first image of the list.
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
            log.info("Post #{}: image moved to the new image list", post.getId());
        }
    }
}
