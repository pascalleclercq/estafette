package org.estafette.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.estafette.facebook.GraphApiClient;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

/** Bouton « Se connecter avec Facebook » : aller-retour OAuth, avec contrôle du paramètre state. */
class FacebookOAuthTest {

    static final String CALLBACK = "http://localhost/admin/facebook/oauth/callback";

    /** L'administrateur « chef » doit exister en base (le menu affiche l'utilisateur connecté). */
    abstract static class WithAdmin {
        @Autowired org.estafette.user.AppUserRepository users;

        @org.junit.jupiter.api.BeforeEach
        void admin() {
            if (users.findByUsername("chef").isEmpty()) {
                users.save(new org.estafette.user.AppUser("chef", "Chef", "{noop}x", org.estafette.user.Role.ADMIN));
            }
        }
    }

    @Nested
    @SpringBootTest(properties = {"facebook.app-id=42", "facebook.app-secret=s3cr3t"})
    @AutoConfigureMockMvc
    class WithScopes extends WithAdmin {

        @Autowired MockMvc mvc;
        @MockitoBean GraphApiClient graph;

        private final MockHttpSession session = new MockHttpSession();

        private String startAndGetState() throws Exception {
            String location = mvc.perform(get("/admin/facebook/oauth/start").session(session).with(user("chef").roles("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andReturn().getResponse().getRedirectedUrl();
            var params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
            assertThat(location).startsWith("https://www.facebook.com/v23.0/dialog/oauth?");
            assertThat(params.getFirst("client_id")).isEqualTo("42");
            assertThat(params.getFirst("redirect_uri")).isEqualTo(java.net.URLEncoder.encode(CALLBACK, java.nio.charset.StandardCharsets.UTF_8));
            assertThat(params.getFirst("scope")).isEqualTo("pages_show_list%2Cpages_read_engagement%2Cpages_manage_posts");
            assertThat(params.getFirst("config_id")).isNull();
            return params.getFirst("state");
        }

        @Test
        void pageShowsTheButtonAndTheCallbackAddress() throws Exception {
            mvc.perform(get("/admin/facebook").with(user("chef").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(Matchers.containsString("Se connecter avec Facebook")))
                .andExpect(content().string(Matchers.containsString(CALLBACK)));
        }

        @Test
        void goodStateExchangesTheCodeAndListsPages() throws Exception {
            String state = startAndGetState();
            when(graph.exchangeCode("42", "s3cr3t", CALLBACK, "CODE")).thenReturn("SHORT");
            when(graph.exchangeForLongLivedToken("42", "s3cr3t", "SHORT")).thenReturn("LONG");
            when(graph.pages("LONG")).thenReturn(List.of(new GraphApiClient.Page("111", "Droit au vélo", "PAGE", List.of())));

            mvc.perform(get("/admin/facebook/oauth/callback").param("code", "CODE").param("state", state)
                    .session(session).with(user("chef").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/facebook"));

            assertThat(session.getAttribute("facebookPages")).asList().hasSize(1);
            mvc.perform(get("/admin/facebook").session(session).with(user("chef").roles("ADMIN")))
                .andExpect(content().string(Matchers.containsString("Choisissez la page à connecter")));
        }

        @Test
        void forgedOrReplayedStateIsRefused() throws Exception {
            startAndGetState();
            mvc.perform(get("/admin/facebook/oauth/callback").param("code", "CODE").param("state", "faux")
                    .session(session).with(user("chef").roles("ADMIN")))
                .andExpect(flash().attribute("error", "Retour de Facebook invalide ou expiré : recommencez."));
            verify(graph, never()).exchangeCode(anyString(), anyString(), anyString(), anyString());
            assertThat(session.getAttribute("facebookPages")).isNull();
        }

        @Test
        void cancellationIsExplained() throws Exception {
            String state = startAndGetState();
            mvc.perform(get("/admin/facebook/oauth/callback").param("error", "access_denied")
                    .param("error_description", "Permissions error").param("state", state)
                    .session(session).with(user("chef").roles("ADMIN")))
                .andExpect(flash().attribute("error", "Connexion Facebook annulée ou refusée : Permissions error"));
        }

        @Test
        void collaboratorsCannotStartTheConnection() throws Exception {
            mvc.perform(get("/admin/facebook/oauth/start").with(user("alice").roles("COLLABORATOR")))
                .andExpect(status().isForbidden());
        }
    }

    @Nested
    @SpringBootTest(properties = {"facebook.app-id=42", "facebook.app-secret=s3cr3t", "facebook.login-config-id=987654"})
    @AutoConfigureMockMvc
    class WithLoginForBusinessConfiguration extends WithAdmin {

        @Autowired MockMvc mvc;

        @Test
        void usesConfigIdInsteadOfScopes() throws Exception {
            String location = mvc.perform(get("/admin/facebook/oauth/start").with(user("chef").roles("ADMIN")))
                .andReturn().getResponse().getRedirectedUrl();
            var params = UriComponentsBuilder.fromUriString(location).build().getQueryParams();
            assertThat(params.getFirst("config_id")).isEqualTo("987654");
            assertThat(params.getFirst("scope")).isNull();
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    class NotConfigured extends WithAdmin {

        @Autowired MockMvc mvc;

        @Test
        void explainsHowToEnableTheButton() throws Exception {
            mvc.perform(get("/admin/facebook").with(user("chef").roles("ADMIN")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("fb-login"))))
                .andExpect(content().string(Matchers.containsString("FACEBOOK_APP_ID")));
            mvc.perform(get("/admin/facebook/oauth/start").with(user("chef").roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/facebook"));
        }
    }
}
