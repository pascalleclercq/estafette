package org.estafette.post;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

/**
 * Modifications des images demandées depuis l'éditeur.
 *
 * @param added   nouveaux fichiers (ajoutés à la fin, dans l'ordre d'envoi)
 * @param removed images existantes à retirer (noms de fichiers)
 * @param cover   image existante à placer en premier (facultatif)
 */
public record ImageChanges(List<MultipartFile> added, List<String> removed, String cover) {

    public static final ImageChanges NONE = new ImageChanges(List.of(), List.of(), null);

    public ImageChanges {
        added = added == null ? List.of() : added.stream().filter(f -> f != null && !f.isEmpty()).toList();
        removed = removed == null ? List.of() : List.copyOf(removed);
    }

    public static ImageChanges add(MultipartFile... files) {
        return new ImageChanges(List.of(files), List.of(), null);
    }
}
