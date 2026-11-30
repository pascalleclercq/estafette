package org.estafette.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Behind the host's HTTPS proxy (Koyeb…), with a real Tomcat server: Tomcat creates the session cookie,
 * so it must itself know that the request came in over HTTPS (same settings as application.properties,
 * which the test configuration file replaces).
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "server.forward-headers-strategy=native",
    "server.tomcat.remoteip.internal-proxies=.*"})
class HttpsProxyTest {

    @LocalServerPort int port;

    private HttpResponse<String> login(boolean throughHttpsProxy) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login"));
        if (throughHttpsProxy) {
            request.header("X-Forwarded-Proto", "https").header("X-Forwarded-For", "203.0.113.7");
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String sessionCookie(HttpResponse<?> response) {
        List<String> cookies = response.headers().allValues("Set-Cookie");
        return cookies.stream().filter(c -> c.startsWith("JSESSIONID=")).findFirst().orElseThrow();
    }

    @Test
    void behindHttpsProxyTheSessionCookieIsSecureAndHstsIsSent() throws Exception {
        HttpResponse<String> response = login(true);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(sessionCookie(response)).contains("Secure").contains("HttpOnly");
        assertThat(response.headers().firstValue("Strict-Transport-Security")).hasValueSatisfying(v -> assertThat(v).contains("max-age="));
    }

    @Test
    void inPlainHttpLocallyTheCookieStaysUsable() throws Exception {
        HttpResponse<String> response = login(false);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(sessionCookie(response)).doesNotContain("Secure");   // otherwise logging in over http://localhost would fail
        assertThat(response.headers().firstValue("Strict-Transport-Security")).isEmpty();
    }
}
