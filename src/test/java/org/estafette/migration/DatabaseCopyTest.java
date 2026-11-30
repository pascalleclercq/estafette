package org.estafette.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.estafette.facebook.FacebookSettings;
import org.estafette.facebook.GraphApiClient;
import org.estafette.image.ImageStorage;
import org.estafette.post.ImageChanges;
import org.estafette.post.Post;
import org.estafette.post.PostRepository;
import org.estafette.post.PostService;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;

/**
 * Copy of a "source" Estafette database (here another in-memory H2 database) into the application's database.
 * The source is built from the application's data (H2 SCRIPT / RUNSCRIPT), then the application's
 * database is emptied and filled again by the copy.
 */
@SpringBootTest(properties = {
    "estafette.copy-from.url=jdbc:h2:mem:copysource;DB_CLOSE_DELAY=-1",
    "estafette.copy-from.username=sa",
    "estafette.copy-from.exit=false"})
@DirtiesContext
class DatabaseCopyTest {

    @Autowired DatabaseCopy copy;
    @Autowired PostService service;
    @Autowired PostRepository posts;
    @Autowired AppUserRepository users;
    @Autowired ImageStorage images;
    @Autowired FacebookSettings facebook;
    @Autowired JdbcTemplate jdbc;
    @Autowired ApplicationContext context;

    @Test
    void copiesEverythingAndContinuesIdentifiers() throws Exception {
        // --- data in the application's database
        jdbc.update("DELETE FROM stored_image"); jdbc.update("DELETE FROM post_image"); jdbc.update("DELETE FROM post");
        jdbc.update("DELETE FROM facebook_connection"); jdbc.update("DELETE FROM app_user");
        AppUser alice = users.save(new AppUser("alice", "Alice", "{noop}secret", Role.COLLABORATOR));
        AppUser chef = users.save(new AppUser("chef", "Chef", "{noop}x", Role.ADMIN));
        Post post = service.create(alice, "Vélorution 🚲", "<p><strong>Fête</strong> du vélo 🎉</p>",
            ImageChanges.add(new MockMultipartFile("images", "a.png", "image/png", new byte[] {1, 2, 3})), null);
        service.submit(post.getId(), alice);
        service.reject(post.getId(), chef, "Ajoute l’heure");
        facebook.connect(new GraphApiClient.Page("111", "Droit au vélo", "EAAGjeton", List.of()), "chef");
        Post before = posts.findById(post.getId()).orElseThrow();
        String image = before.getImages().getFirst();

        // --- the source = an exact copy, in another database
        jdbc.execute("SCRIPT TO 'target/copysource.sql'");
        try (var c = java.sql.DriverManager.getConnection("jdbc:h2:mem:copysource;DB_CLOSE_DELAY=-1", "sa", "")) {
            c.createStatement().execute("DROP ALL OBJECTS");
            c.createStatement().execute("RUNSCRIPT FROM 'target/copysource.sql'");
        }

        // --- the target contains data: refused without confirmation
        assertThatThrownBy(() -> copy.copy()).hasMessageContaining("contient déjà des données");

        // --- target emptied as on first startup, then copy
        jdbc.update("DELETE FROM stored_image"); jdbc.update("DELETE FROM post_image"); jdbc.update("DELETE FROM post");
        jdbc.update("DELETE FROM facebook_connection"); jdbc.update("DELETE FROM app_user");
        Map<String, Integer> counts = copy.copy();

        assertThat(counts).containsEntry("app_user", 2).containsEntry("post", 1).containsEntry("post_image", 1)
            .containsEntry("stored_image", 1).containsEntry("facebook_connection", 1);
        Post after = posts.findById(post.getId()).orElseThrow();
        assertThat(after.getTitle()).isEqualTo("Vélorution 🚲");
        assertThat(after.getContentHtml()).isEqualTo(before.getContentHtml());
        assertThat(after.getReviewComment()).isEqualTo("Ajoute l’heure");
        assertThat(after.getCreatedAt()).isEqualTo(before.getCreatedAt());
        assertThat(after.getAuthor().getUsername()).isEqualTo("alice");
        assertThat(images.load(image).orElseThrow().bytes()).containsExactly(1, 2, 3);
        assertThat(facebook.current().token()).isEqualTo("EAAGjeton");

        // IDs continue after the copied data
        Post next = service.create(alice, "Suivante", "<p>x</p>", ImageChanges.NONE, null);
        assertThat(next.getId()).isGreaterThan(post.getId());
    }
}
