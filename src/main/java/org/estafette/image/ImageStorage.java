package org.estafette.image;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stockage des images jointes aux publications. Deux implémentations, choisies par
 * {@code estafette.images.storage} :
 * <ul>
 *   <li>{@code database} (défaut) : dans la base, l'application ne garde rien sur son disque (cloud, conteneurs) ;</li>
 *   <li>{@code file} : dans le dossier {@code app.upload-dir}.</li>
 * </ul>
 * Une image est identifiée par un nom unique ({@code <uuid>.jpg}) qui ne change jamais.
 */
public interface ImageStorage {

    Map<String, String> EXTENSIONS = Map.of(
        "image/jpeg", ".jpg",
        "image/png", ".png",
        "image/gif", ".gif");

    /** Enregistre l'image et renvoie son nom, ou {@code null} si aucun fichier n'a été envoyé. */
    String store(MultipartFile file);

    Optional<ImageData> load(String name);

    void delete(String name);

    /** Vérifie le format et fabrique un nom unique. */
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

    /** Un nom d'image valide : pas de chemin, pas de « .. ». */
    static boolean isValidName(String name) {
        return name != null && name.matches("[A-Za-z0-9-]+\\.(jpg|png|gif)");
    }
}
