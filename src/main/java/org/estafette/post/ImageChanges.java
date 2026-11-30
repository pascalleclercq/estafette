package org.estafette.post;

import java.util.List;

import org.springframework.web.multipart.MultipartFile;

/**
 * Image changes requested from the editor.
 *
 * @param added   new files (appended at the end, in upload order)
 * @param removed existing images to remove (file names)
 * @param cover   existing image to move first (optional)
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
