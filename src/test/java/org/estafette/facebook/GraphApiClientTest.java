package org.estafette.facebook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.json.JsonMapper;

import static org.hamcrest.Matchers.startsWith;

class GraphApiClientTest {

    private MockRestServiceServer server;
    private GraphApiClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        FacebookProperties props = new FacebookProperties(null, null, null, "v23.0", "https://graph.facebook.com", null, null, null, "https://www.facebook.com");
        client = new GraphApiClient(props, JsonMapper.builder().build(), builder);
    }

    @Test
    void exchangesTokenThenListsPages() {
        server.expect(requestTo(startsWith("https://graph.facebook.com/v23.0/oauth/access_token")))
            .andExpect(queryParam("grant_type", "fb_exchange_token"))
            .andExpect(queryParam("client_id", "42"))
            .andExpect(queryParam("client_secret", "s3cr3t"))
            .andExpect(queryParam("fb_exchange_token", "SHORT"))
            .andRespond(withSuccess("{\"access_token\":\"LONG\",\"token_type\":\"bearer\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("https://graph.facebook.com/v23.0/me/accounts")))
            .andExpect(queryParam("access_token", "LONG"))
            .andRespond(withSuccess("""
                {"data":[
                  {"id":"111","name":"Droit au vélo","access_token":"PAGE1","tasks":["ANALYZE","CREATE_CONTENT","MANAGE"]},
                  {"id":"222","name":"Autre page","access_token":"PAGE2","tasks":["ANALYZE"]}
                ]}""", MediaType.APPLICATION_JSON));

        String longLived = client.exchangeForLongLivedToken("42", "s3cr3t", "SHORT");
        var pages = client.pages(longLived);

        assertThat(pages).hasSize(2);
        assertThat(pages.get(0).name()).isEqualTo("Droit au vélo");
        assertThat(pages.get(0).accessToken()).isEqualTo("PAGE1");
        assertThat(pages.get(0).canPublish()).isTrue();
        assertThat(pages.get(1).canPublish()).isFalse();
        server.verify();
    }

    @Test
    void exchangesOAuthCodeForUserToken() {
        server.expect(requestTo(startsWith("https://graph.facebook.com/v23.0/oauth/access_token")))
            .andExpect(queryParam("client_id", "42"))
            .andExpect(queryParam("client_secret", "s3cr3t"))
            .andExpect(queryParam("redirect_uri", "https://estafette.example.org/admin/facebook/oauth/callback"))
            .andExpect(queryParam("code", "CODE123"))
            .andRespond(withSuccess("{\"access_token\":\"SHORT\",\"token_type\":\"bearer\"}", MediaType.APPLICATION_JSON));

        assertThat(client.exchangeCode("42", "s3cr3t", "https://estafette.example.org/admin/facebook/oauth/callback", "CODE123"))
            .isEqualTo("SHORT");
        server.verify();
    }

    @Test
    void publishesTextOnFeed() {
        server.expect(requestTo("https://graph.facebook.com/v23.0/111/feed"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().formDataContains(java.util.Map.of("message", "Bonjour 🚲", "access_token", "PAGE1")))
            .andRespond(withSuccess("{\"id\":\"111_999\"}", MediaType.APPLICATION_JSON));

        assertThat(client.publish("111", "PAGE1", "Bonjour 🚲", java.util.List.of())).isEqualTo("111_999");
        server.verify();
    }

    @Test
    void severalImagesAreUploadedUnpublishedThenAttachedToOnePost() {
        var a = new org.estafette.image.ImageData("a.png", "image/png", new byte[] {1});
        var b = new org.estafette.image.ImageData("b.png", "image/png", new byte[] {2});
        server.expect(requestTo("https://graph.facebook.com/v23.0/111/photos")).andExpect(method(HttpMethod.POST))
            .andExpect(content().multipartDataContains(java.util.Map.of("published", "false", "access_token", "PAGE1")))
            .andRespond(withSuccess("{\"id\":\"P1\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.facebook.com/v23.0/111/photos")).andExpect(method(HttpMethod.POST))
            .andRespond(withSuccess("{\"id\":\"P2\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://graph.facebook.com/v23.0/111/feed")).andExpect(method(HttpMethod.POST))
            .andExpect(content().formDataContains(java.util.Map.of(
                "message", "Album",
                "attached_media[0]", "{\"media_fbid\":\"P1\"}",
                "attached_media[1]", "{\"media_fbid\":\"P2\"}")))
            .andRespond(withSuccess("{\"id\":\"111_555\"}", MediaType.APPLICATION_JSON));

        assertThat(client.publish("111", "PAGE1", "Album", java.util.List.of(a, b))).isEqualTo("111_555");
        server.verify();
    }

    @Test
    void singleImageIsOnePhotoPostWithCaption() {
        var a = new org.estafette.image.ImageData("a.png", "image/png", new byte[] {1});
        server.expect(requestTo("https://graph.facebook.com/v23.0/111/photos"))
            .andExpect(content().multipartDataContains(java.util.Map.of("caption", "Photo")))
            .andRespond(withSuccess("{\"id\":\"P1\",\"post_id\":\"111_777\"}", MediaType.APPLICATION_JSON));

        assertThat(client.publish("111", "PAGE1", "Photo", java.util.List.of(a))).isEqualTo("111_777");
        server.verify();
    }

    @Test
    void facebookErrorMessageIsShownWithoutSecrets() {
        server.expect(requestTo(startsWith("https://graph.facebook.com/v23.0/oauth/access_token")))
            .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":{\"message\":\"Error validating client secret.\",\"type\":\"OAuthException\",\"code\":1}}"));

        assertThatThrownBy(() -> client.exchangeForLongLivedToken("42", "s3cr3t", "SHORT"))
            .isInstanceOf(PublishException.class)
            .hasMessage("Échange du jeton : Error validating client secret.");
    }

    @Test
    void redactsTokensFromNetworkErrors() {
        assertThat(GraphApiClient.redact("I/O error on GET \"https://x/me?fields=a&access_token=EAAB123&client_secret=abc&code=XYZ\": timeout"))
            .isEqualTo("I/O error on GET \"https://x/me?fields=a&access_token=***&client_secret=***&code=***\": timeout");
    }
}
