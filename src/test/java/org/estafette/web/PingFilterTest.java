package org.estafette.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import jakarta.persistence.EntityManagerFactory;

/** With a real Tomcat: /ping answers without authentication, without a session and without touching the database. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
    "app.scheduler.enabled=false",   // the scheduler would run its own queries during the measurement
    "spring.jpa.properties.hibernate.generate_statistics=true"})
class PingFilterTest {

    @LocalServerPort int port;
    @Autowired EntityManagerFactory emf;

    private HttpResponse<String> send(String method, String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .method(method, HttpRequest.BodyPublishers.noBody()).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    private long statements() {
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        return stats.getPrepareStatementCount();
    }

    @Test
    void pingAnswersOkWithoutSessionCookie() throws Exception {
        HttpResponse<String> response = send("GET", "/ping");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo("ok\n");
        assertThat(response.headers().allValues("Set-Cookie")).isEmpty();
        assertThat(response.headers().firstValue("Cache-Control")).hasValue("no-store");

        assertThat(send("HEAD", "/ping").statusCode()).isEqualTo(200);
        assertThat(send("POST", "/ping").statusCode()).isEqualTo(405);
    }

    @Test
    void pingDoesNotQueryTheDatabase() throws Exception {
        long before = statements();
        for (int i = 0; i < 3; i++) {
            assertThat(send("GET", "/ping").statusCode()).isEqualTo(200);
        }
        assertThat(statements()).isEqualTo(before);

        // control of the measurement: an ordinary page does read the database (Facebook connection)
        assertThat(send("GET", "/login").statusCode()).isEqualTo(200);
        assertThat(statements()).isGreaterThan(before);
    }

    @Test
    void otherPathsStillRequireLogin() throws Exception {
        HttpResponse<String> response = send("GET", "/ping/x");
        assertThat(response.statusCode()).isEqualTo(302);   // redirect to /login
    }
}
