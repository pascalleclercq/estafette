package org.estafette.image;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Storage of the images attached to posts. Two implementations, selected by
 * {@code estafette.images.storage} :
 * <ul>
 *   <li>{@code database} (default): in the database, the application keeps nothing on its disk (cloud, containers);</li>
 *   <li>{@code file}: in the {@code app.upload-dir} folder.</li>
 * </ul>
 * An image is identified by a unique name ({@code <uuid>.jpg}) that never changes.
 */
public interface ImageStorage {

    Map<String, String> EXTENSIONS = Map.of(
        "image/jpeg", ".jpg",
        "image/png", ".png",
        "image/gif", ".gif");

    /** Stores the image and returns its name, or {@code null} if no file was uploaded. */
    String store(MultipartFile file);

    Optional<ImageData> load(String name);

    void delete(String name);

    /** Checks the format and builds a unique name. */
    static String newName(MultipartFile file) {
        String ext = EXTENSIONS.get(file.getContentType());
        if (ext == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Formats d'image acceptés : JPEG, PNG, GIF.");
        }
        return UUID.randomUUID() + ext;
    }

    static String contentTypeOf(String name) {
        return EXTENSIONS.entrySet().stream()
            .filter(e -> name.endsWith(e.getValue()))
            .map(Map.Entry::getKey)
            .findFirst().orElse("application/octet-stream");
    }

    /** A valid image name: no path, no "..". */
    static boolean isValidName(String name) {
        return name != null && name.matches("[A-Za-z0-9-]+\\.(jpg|png|gif)");
    }
}
