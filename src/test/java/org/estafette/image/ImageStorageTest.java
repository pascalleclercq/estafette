package org.estafette.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;

import org.estafette.post.ImageChanges;
import org.estafette.post.Post;
import org.estafette.post.PostRepository;
import org.estafette.post.PostService;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class ImageStorageTest {

    private static MockMultipartFile png(byte... bytes) {
        return new MockMultipartFile("images", "photo.png", "image/png", bytes);
    }

    /** Stockage par défaut : en base, avec import des anciens fichiers au démarrage. */
    @Nested
    @SpringBootTest
    class InDatabase {

        @Autowired ImageStorage storage;
        @Autowired DatabaseImageStorage database;
        @Autowired StoredImageRepository stored;
        @Autowired PostService service;
        @Autowired PostRepository posts;
        @Autowired AppUserRepository users;
        @Value("${app.upload-dir}") Path uploadDir;

        @Test
        void databaseIsTheDefault() {
            assertThat(storage).isInstanceOf(DatabaseImageStorage.class);
        }

        @Test
        void storesLoadsAndDeletes() {
            String name = storage.store(png((byte) 1, (byte) 2, (byte) 3));
            assertThat(name).matches("[a-f0-9-]{36}\\.png");
            ImageData img = storage.load(name).orElseThrow();
            assertThat(img.bytes()).containsExactly(1, 2, 3);
            assertThat(img.contentType()).isEqualTo("image/png");
            storage.delete(name);
            assertThat(storage.load(name)).isEmpty();
        }

        @Test
        void imagesLeftOnDiskByOlderVersionsAreImported() throws Exception {
            posts.deleteAll();
            users.deleteAll();
            AppUser alice = users.save(new AppUser("alice", "Alice", "{noop}x", Role.COLLABORATOR));
            Post post = service.create(alice, "Ancienne", "<p>x</p>", ImageChanges.add(png((byte) 9)), null);
            String name = posts.findById(post.getId()).orElseThrow().getImages().getFirst();

            stored.deleteById(name);                                  // comme une image d'une version précédente :
            Files.createDirectories(uploadDir);                       // seulement sur le disque
            Files.write(uploadDir.resolve(name), new byte[] {4, 5, 6});
            assertThat(storage.load(name)).isEmpty();

            database.importFilesFromDisk();

            assertThat(storage.load(name).orElseThrow().bytes()).containsExactly(4, 5, 6);
        }
    }

    /** Stockage sur disque, au choix (estafette.images.storage=file). */
    @Nested
    class OnDisk {

        @TempDir Path dir;

        @Test
        void storesLoadsDeletesAndRefusesUnsafeNames() throws Exception {
            FileImageStorage storage = new FileImageStorage(dir);
            String name = storage.store(png((byte) 7));
            assertThat(dir.resolve(name)).exists();
            assertThat(storage.load(name).orElseThrow().bytes()).containsExactly(7);

            Files.write(dir.getParent().resolve("secret.png"), new byte[] {1});
            assertThat(storage.load("../secret.png")).isEmpty();      // pas de sortie du dossier

            storage.delete(name);
            assertThat(dir.resolve(name)).doesNotExist();
        }

        @Test
        void refusesNonImages() throws Exception {
            FileImageStorage storage = new FileImageStorage(dir);
            assertThatThrownBy(() -> storage.store(new MockMultipartFile("images", "x.pdf", "application/pdf", new byte[] {1})))
                .isInstanceOf(ResponseStatusException.class);
        }
    }

    /** Le choix se fait par configuration. */
    @Nested
    @SpringBootTest(properties = "estafette.images.storage=file")
    class FileModeSelected {

        @Autowired ImageStorage storage;

        @Test
        void fileStorageIsUsed() {
            assertThat(storage).isInstanceOf(FileImageStorage.class);
        }
    }
}
