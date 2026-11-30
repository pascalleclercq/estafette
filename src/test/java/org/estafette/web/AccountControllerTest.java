package org.estafette.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class AccountControllerTest {

    @Autowired MockMvc mvc;
    @Autowired AppUserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired org.estafette.post.PostRepository posts;

    @BeforeEach
    void setUp() {
        posts.deleteAll();
        users.deleteAll();
        users.save(new AppUser("camille", "Camille", encoder.encode("ancien-mdp"), Role.COLLABORATOR));
    }

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request) {
        return request.with(user("camille").roles("COLLABORATOR")).with(csrf());
    }

    private String hash() {
        return users.findByUsername("camille").orElseThrow().getPasswordHash();
    }

    @Test
    void pageShowsAccountAndIsLinkedFromTheMenu() throws Exception {
        mvc.perform(as(get("/account")))
            .andExpect(status().isOk())
            .andExpect(content().string(Matchers.containsString("Changer de mot de passe")))
            .andExpect(content().string(Matchers.containsString("<span class=\"account-name\">Camille</span>")));
    }

    @Test
    void anonymousIsSentToLogin() throws Exception {
        mvc.perform(get("/account")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
    }

    @Test
    void changesPasswordWhenCurrentOneIsRight() throws Exception {
        mvc.perform(as(post("/account/password")
                .param("currentPassword", "ancien-mdp").param("newPassword", "nouveau-mdp").param("confirmPassword", "nouveau-mdp")))
            .andExpect(flash().attribute("success", "Mot de passe modifié."));
        assertThat(encoder.matches("nouveau-mdp", hash())).isTrue();
    }

    @Test
    void refusesWrongCurrentPasswordMismatchAndTooShort() throws Exception {
        String before = hash();
        mvc.perform(as(post("/account/password")
                .param("currentPassword", "faux").param("newPassword", "nouveau-mdp").param("confirmPassword", "nouveau-mdp")))
            .andExpect(flash().attribute("error", "Mot de passe actuel incorrect."));
        mvc.perform(as(post("/account/password")
                .param("currentPassword", "ancien-mdp").param("newPassword", "nouveau-mdp").param("confirmPassword", "autre-mdp")))
            .andExpect(flash().attribute("error", "Les deux nouveaux mots de passe ne sont pas identiques."));
        mvc.perform(as(post("/account/password")
                .param("currentPassword", "ancien-mdp").param("newPassword", "court").param("confirmPassword", "court")))
            .andExpect(flash().attribute("error", "Le mot de passe doit faire au moins 8 caractères."));
        assertThat(hash()).isEqualTo(before);
    }

    @Test
    void setsAndClearsEmail() throws Exception {
        mvc.perform(as(post("/account/email").param("email", "pas-une-adresse")))
            .andExpect(flash().attribute("error", "Adresse e-mail invalide : pas-une-adresse"));
        mvc.perform(as(post("/account/email").param("email", " camille@asso.test ")))
            .andExpect(flash().attribute("success", "Adresse e-mail enregistrée."));
        assertThat(users.findByUsername("camille").orElseThrow().getEmail()).isEqualTo("camille@asso.test");
        mvc.perform(as(post("/account/email").param("email", "")));
        assertThat(users.findByUsername("camille").orElseThrow().getEmail()).isNull();
    }
}
