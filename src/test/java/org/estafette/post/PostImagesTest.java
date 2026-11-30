package org.estafette.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.estafette.image.ImageStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = "app.max-images=3")
class PostImagesTest {

    @Autowired PostService service;
    @Autowired PostRepository posts;
    @Autowired AppUserRepository users;
    @Autowired ImageStorage storage;
    @Autowired ImageMigration migration;

    AppUser alice;

    @BeforeEach
    void setUp() {
        posts.deleteAll();
        users.deleteAll();
        alice = users.save(new AppUser("alice", "Alice", "{noop}x", Role.COLLABORATOR));
    }

    private static MockMultipartFile png(String name) {
        return new MockMultipartFile("images", name + ".png", "image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G'});
    }

    @Test
    void addRemoveAndChooseCover() {
        Post post = service.create(alice, "Album", "<p>Balade</p>", ImageChanges.add(png("a"), png("b")), null);
        List<String> initial = new ArrayList<>(reload(post).getImages());
        assertThat(initial).hasSize(2);
        String a = initial.get(0), b = initial.get(1);

        // ajoute c, retire a, met c… non : met b en premier
        service.update(post.getId(), alice, "Album", "<p>Balade</p>",
            new ImageChanges(List.of(png("c")), List.of(a), b), null);
        List<String> now = reload(post).getImages();
        assertThat(now).hasSize(2).startsWith(b);
        assertThat(storage.load(a)).as("image retirée supprimée du stockage").isEmpty();
        assertThat(storage.load(now.get(1))).isPresent();
        assertThat(storage.load(b).orElseThrow().contentType()).isEqualTo("image/png");
    }

    @Test
    void limitIsEnforced() {
        Post post = service.create(alice, "Album", "<p>x</p>", ImageChanges.add(png("a"), png("b"), png("c")), null);
        assertThatThrownBy(() -> service.update(post.getId(), alice, "Album", "<p>x</p>", ImageChanges.add(png("d")), null))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("au plus 3 images");
        assertThat(reload(post).getImages()).hasSize(3);
    }

    @Test
    void imageOnlyPostIsPublishable() {
        Post post = service.create(alice, "Photo", "", ImageChanges.add(png("a")), null);
        service.submit(post.getId(), alice);
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.SUBMITTED);
    }

    @Test
    void legacySingleImageIsMigrated() throws Exception {
        Post post = service.create(alice, "Ancienne", "<p>x</p>", ImageChanges.add(png("new")), null);
        Post loaded = reload(post);
        loaded.setLegacyImageFile("ancienne.jpg");
        posts.save(loaded);

        migration.run(null);
        Post migrated = reload(post);
        assertThat(migrated.getImages()).startsWith("ancienne.jpg").hasSize(2);
        assertThat(migrated.getLegacyImageFile()).isNull();
    }

    private Post reload(Post post) {
        return posts.findById(post.getId()).orElseThrow();
    }
}
