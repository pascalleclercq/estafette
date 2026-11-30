package org.estafette.image;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Images in the database: the application keeps nothing on its disk, and there is only one thing to back up (the database).
 * At startup, images still on disk ({@code app.upload-dir}, earlier versions) are imported.
 */
@Component
@ConditionalOnProperty(name = "estafette.images.storage", havingValue = "database", matchIfMissing = true)
public class DatabaseImageStorage implements ImageStorage {

    private static final Logger log = LoggerFactory.getLogger(DatabaseImageStorage.class);

    private final StoredImageRepository images;
    private final JdbcClient jdbc;
    private final Path legacyDir;

    public DatabaseImageStorage(StoredImageRepository images, JdbcClient jdbc, @Value("${app.upload-dir}") Path legacyDir) {
        this.images = images;
        this.jdbc = jdbc;
        this.legacyDir = legacyDir.toAbsolutePath().normalize();
    }

    @Override
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            return null;
        }
        String name = ImageStorage.newName(file);
        try {
            images.save(new StoredImage(name, file.getContentType(), file.getBytes()));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return name;
    }

    @Override
    public Optional<ImageData> load(String name) {
        if (!ImageStorage.isValidName(name)) {
            return Optional.empty();
        }
        return images.findById(name).map(i -> new ImageData(i.getName(), i.getContentType(), i.getData()));
    }

    @Override
    public void delete(String name) {
        if (name != null && images.existsById(name)) {
            images.deleteById(name);
        }
    }

    /** Imports into the database the post images that are still only on disk. */
    @EventListener(ApplicationReadyEvent.class)
    public void importFilesFromDisk() {
        List<String> referenced = jdbc.sql("SELECT DISTINCT file FROM post_image").query(String.class).list();
        int imported = 0;
        for (String name : referenced) {
            if (images.existsById(name) || !ImageStorage.isValidName(name)) {
                continue;
            }
            Path file = legacyDir.resolve(name);
            if (!Files.isRegularFile(file)) {
                log.warn("Image \"{}\" not found, neither in the database nor in {}", name, legacyDir);
                continue;
            }
            try {
                images.save(new StoredImage(name, ImageStorage.contentTypeOf(name), Files.readAllBytes(file)));
                imported++;
            } catch (IOException e) {
                log.warn("Impossible d'importer l'image {} : {}", file, e.getMessage());
            }
        }
        if (imported > 0) {
            log.info("{} image(s) imported from {} into the database. Once checked, this folder can be deleted.",
                imported, legacyDir);
        }
    }
}
