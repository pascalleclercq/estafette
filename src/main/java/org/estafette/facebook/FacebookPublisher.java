package org.estafette.facebook;

import java.util.List;

import org.estafette.image.ImageData;

public interface FacebookPublisher {

    /**
     * Publishes to the Facebook Page.
     *
     * @param message text of the post (plain text)
     * @param images  attached images, in order (empty list: text only)
     * @return ID of the post created by Facebook
     * @throws PublishException if Facebook rejects the post
     */
    String publish(String message, List<ImageData> images);

    /** {@code true} if posts are really sent to Facebook. */
    boolean isLive();
}
