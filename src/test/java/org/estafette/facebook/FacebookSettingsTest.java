package org.estafette.facebook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"facebook.page-id=CONF_ID", "facebook.page-access-token=CONF_TOKEN", "facebook.page-name=Conf"})
class FacebookSettingsTest {

    @Autowired FacebookSettings settings;
    @Autowired RoutingFacebookPublisher publisher;
    @Autowired FacebookConnectionRepository connections;

    @BeforeEach
    void clean() {
        settings.disconnect();
    }

    private String rawStoredToken() {
        return connections.findById(FacebookConnection.SINGLETON_ID).orElseThrow().getPageAccessToken();
    }

    @Test
    void pageConnectedFromInterfaceWinsOverConfiguration() {
        assertThat(settings.current().source()).isEqualTo(FacebookSettings.Source.CONFIGURATION);
        assertThat(settings.current().pageId()).isEqualTo("CONF_ID");

        settings.connect(new GraphApiClient.Page("UI_ID", "Droit au vélo", "UI_TOKEN", List.of("CREATE_CONTENT")), "admin");
        FacebookSettings.Current current = settings.current();
        assertThat(current.source()).isEqualTo(FacebookSettings.Source.INTERFACE);
        assertThat(current.pageId()).isEqualTo("UI_ID");
        assertThat(current.token()).isEqualTo("UI_TOKEN");
        assertThat(current.connectedBy()).isEqualTo("admin");
        assertThat(current.toString()).doesNotContain("UI_TOKEN");
        assertThat(publisher.isLive()).isTrue();

        settings.disconnect();
        assertThat(settings.current().source()).isEqualTo(FacebookSettings.Source.CONFIGURATION);
    }

    @Test
    void tokenIsStoredEncrypted() {
        settings.connect(new GraphApiClient.Page("UI_ID", "Page", "EAAGsecretDePage", List.of()), "admin");
        assertThat(rawStoredToken()).startsWith("enc:v1:").doesNotContain("EAAGsecretDePage");
        assertThat(settings.current().token()).isEqualTo("EAAGsecretDePage");
    }

    @Test
    void legacyPlainTokenIsEncryptedAtStartup() {
        connections.save(new FacebookConnection("OLD_ID", "Ancienne", "EAAGjetonEnClair", "admin")); // comme avant
        settings.encryptLegacyToken();
        assertThat(rawStoredToken()).startsWith("enc:v1:").doesNotContain("EAAGjetonEnClair");
        assertThat(settings.current().token()).isEqualTo("EAAGjetonEnClair");
    }

    @Test
    void unreadableTokenFailsLoudlyInsteadOfSimulating() {
        connections.save(new FacebookConnection("UI_ID", "Page", "enc:v1:chiffre-avec-une-autre-cle", "admin"));
        FacebookSettings.Current current = settings.current();
        assertThat(current.isConfigured()).isTrue();
        assertThat(current.isTokenUnreadable()).isTrue();
        assertThat(publisher.isLive()).isTrue();
        assertThatThrownBy(() -> publisher.publish("Bonjour", List.of()))
            .isInstanceOf(PublishException.class)
            .hasMessageContaining("Reconnectez la page");
    }
}
