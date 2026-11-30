package org.estafette.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.estafette.post.ImageChanges;
import org.estafette.post.Post;
import org.estafette.post.PostRepository;
import org.estafette.post.PostService;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/** Affiche réellement chaque page : attrape les erreurs de template (Thymeleaf) que les tests de service ne voient pas. */
@SpringBootTest
@AutoConfigureMockMvc
class PagesRenderTest {

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    @Autowired PostRepository posts;
    @Autowired PostService service;

    Post withImages;
    Post textOnly;

    @BeforeEach
    void setUp() {
        posts.deleteAll();
        users.deleteAll();
        AppUser admin = users.save(new AppUser("chef", "Chef", "{noop}x", Role.ADMIN));
        users.save(new AppUser("alice", "Alice", "{noop}x", Role.COLLABORATOR));
        MockMultipartFile[] six = new MockMultipartFile[6];
        for (int i = 0; i < 6; i++) {
            six[i] = new MockMultipartFile("images", i + ".png", "image/png", new byte[] {1});
        }
        withImages = service.create(admin, "Album", "<p>Balade <strong>vélo</strong></p>", ImageChanges.add(six), null);
        textOnly = service.create(admin, "Texte", "<p>Bonjour</p>", ImageChanges.NONE, null);
    }

    @Test
    void adminPagesRender() throws Exception {
        var admin = user("chef").roles("ADMIN");
        for (String url : new String[] {"/posts", "/posts/new", "/admin/queue", "/admin/users", "/admin/facebook", "/admin/pages",
                "/posts/" + textOnly.getId(), "/posts/" + textOnly.getId() + "/edit"}) {
            mvc.perform(get(url).with(admin)).andExpect(status().isOk());
        }
        mvc.perform(get("/posts/" + withImages.getId()).with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("fb-mosaic n5")))
            .andExpect(content().string(Matchers.containsString("+1")));
        mvc.perform(get("/posts/" + withImages.getId() + "/edit").with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("name=\"removeImages\"")));
    }

    @Autowired org.estafette.facebook.FacebookSettings facebook;
    @Autowired org.estafette.facebook.FacebookConnectionRepository connections;

    @Test
    void facebookPageShowsEncryptionStateAndUnreadableToken() throws Exception {
        var admin = user("chef").roles("ADMIN");
        facebook.connect(new org.estafette.facebook.GraphApiClient.Page("111", "Droit au vélo", "EAAGjeton", java.util.List.of()), "chef");
        mvc.perform(get("/admin/facebook").with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("Le jeton de la page est chiffré")))
            .andExpect(content().string(Matchers.not(Matchers.containsString("EAAGjeton"))));

        facebook.disconnect();
        connections.save(new org.estafette.facebook.FacebookConnection("111", "Droit au vélo", "enc:v1:autre-cle", "chef"));
        mvc.perform(get("/admin/facebook").with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("illisible")));
        facebook.disconnect();
    }

    @Test
    void imagesAreServedFromStorageWithCache() throws Exception {
        var admin = user("chef").roles("ADMIN");
        String name = posts.findById(withImages.getId()).orElseThrow().getImages().getFirst();
        mvc.perform(get("/posts/" + withImages.getId() + "/images/" + name).with(admin))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("image/png"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Cache-Control", Matchers.containsString("max-age=")));
        // une image qui n'appartient pas à cette publication : 404
        mvc.perform(get("/posts/" + textOnly.getId() + "/images/" + name).with(admin)).andExpect(status().isNotFound());
    }

    @Test
    void collaboratorAndLoginPagesRender() throws Exception {
        mvc.perform(get("/login")).andExpect(status().isOk());
        var alice = user("alice").roles("COLLABORATOR");
        mvc.perform(get("/posts").with(alice)).andExpect(status().isOk());
        mvc.perform(get("/posts/new").with(alice)).andExpect(status().isOk());
        mvc.perform(get("/admin/facebook").with(alice)).andExpect(status().isForbidden());
    }

    @Autowired org.estafette.mention.PageBook book;
    @Autowired org.estafette.mention.MentionablePageRepository bookEntries;

    @Test
    void pageBookMentionsAndPublishedListOfPagesToTag() throws Exception {
        bookEntries.deleteAll();
        book.add("Mairie de Lille", "facebook.com/MairieDeLille", null);
        var admin = user("chef").roles("ADMIN");
        mvc.perform(get("/admin/pages").with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("https://www.facebook.com/MairieDeLille")));
        // l'éditeur de tous (collaborateurs compris) lit le carnet
        mvc.perform(get("/mentions").with(user("alice").roles("COLLABORATOR")))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("\"name\":\"Mairie de Lille\"")));
        mvc.perform(get("/admin/pages").with(user("alice").roles("COLLABORATOR"))).andExpect(status().isForbidden());

        AppUser chef = users.findByUsername("chef").orElseThrow();
        Post post = service.create(chef, "Merci", "<p>Merci <span class=\"mention\" data-name=\"Mairie de Lille\" "
            + "data-url=\"https://www.facebook.com/MairieDeLille\">Mairie de Lille</span></p>", ImageChanges.NONE, null);
        mvc.perform(get("/posts/" + post.getId()).with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("Pages mentionnées")))
            .andExpect(content().string(Matchers.containsString("href=\"https://www.facebook.com/MairieDeLille\"")));
        mvc.perform(get("/posts/" + post.getId() + "/edit").with(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("class=\"mention\"")));
        bookEntries.deleteAll();
    }
}
