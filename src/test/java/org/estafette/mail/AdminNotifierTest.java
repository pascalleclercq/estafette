package org.estafette.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.estafette.post.ImageChanges;
import org.estafette.post.Post;
import org.estafette.post.PostRepository;
import org.estafette.post.PostService;
import org.estafette.post.PostStatus;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

@SpringBootTest(properties = "estafette.mail.from=Estafette <estafette@asso.test>")
class AdminNotifierTest {

    @TestConfiguration
    static class Config {
        @Bean
        JavaMailSender mailSender() {
            return mock(JavaMailSender.class);
        }
    }

    @Autowired JavaMailSender mail;
    @Autowired PostService service;
    @Autowired PostRepository posts;
    @Autowired AppUserRepository users;

    AppUser alice, chef;

    @BeforeEach
    void setUp() {
        reset(mail);
        posts.deleteAll();
        users.deleteAll();
        alice = users.save(new AppUser("alice", "Alice", "{noop}x", Role.COLLABORATOR));
        alice.setEmail("alice@asso.test");                          // collaboratrice : jamais notifiée
        users.save(alice);
        chef = new AppUser("chef", "Chef", "{noop}x", Role.ADMIN);
        chef.setEmail("chef@asso.test");
        chef = users.save(chef);
        AppUser sansMail = users.save(new AppUser("admin2", "Sans mail", "{noop}x", Role.ADMIN));
        AppUser inactif = new AppUser("ancien", "Ancien", "{noop}x", Role.ADMIN);
        inactif.setEmail("ancien@asso.test");
        inactif.setEnabled(false);
        users.save(inactif);
    }

    private List<SimpleMailMessage> sent() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail, atLeastOnce()).send(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void submittingNotifiesOnlyActiveAdminsWithEmail() {
        Instant wish = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.MINUTES);
        Post post = service.create(alice, "Vélorution", "<p>Rendez-vous <strong>samedi</strong></p>", ImageChanges.NONE, wish);
        service.submit(post.getId(), alice);

        List<SimpleMailMessage> messages = sent();
        assertThat(messages).hasSize(1);
        SimpleMailMessage m = messages.getFirst();
        assertThat(m.getTo()).containsExactly("chef@asso.test");
        assertThat(m.getFrom()).isEqualTo("Estafette <estafette@asso.test>");
        assertThat(m.getSubject()).isEqualTo("[Estafette] À valider : « Vélorution »");
        assertThat(m.getText())
            .startsWith("Bonjour Chef,")
            .contains("Alice a envoyé une publication pour validation.")
            .contains("Date de publication souhaitée :")
            .contains("Rendez-vous 𝘀𝗮𝗺𝗲𝗱𝗶")                       // le texte tel qu'il partira sur Facebook
            .contains("https://estafette.test/posts/" + post.getId());
    }

    @Test
    void failedScheduledPublicationNotifiesAdmins() {
        Post post = service.create(alice, "Trop tard", "<p>x</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);
        Instant when = Instant.now().plus(Duration.ofHours(1));
        service.approveAndSchedule(post.getId(), chef, when);
        reset(mail);

        service.publishDue(when.plus(Duration.ofHours(5)));  // application arrêtée : trop tard
        assertThat(posts.findById(post.getId()).orElseThrow().getStatus()).isEqualTo(PostStatus.FAILED);

        SimpleMailMessage m = sent().getFirst();
        assertThat(m.getSubject()).isEqualTo("[Estafette] Échec de publication programmée : « Trop tard »");
        assertThat(m.getText()).contains("Raison : Non publiée : l'heure prévue est dépassée");
    }

    @Test
    void smtpFailureDoesNotBreakSubmission() {
        doThrow(new MailSendException("serveur SMTP injoignable")).when(mail).send(any(SimpleMailMessage.class));
        Post post = service.create(alice, "Malgré tout", "<p>x</p>", ImageChanges.NONE, null);

        service.submit(post.getId(), alice);

        assertThat(posts.findById(post.getId()).orElseThrow().getStatus()).isEqualTo(PostStatus.SUBMITTED);
    }

    @Test
    void noAdminWithEmailMeansNoMail() {
        chef.setEmail(null);
        users.save(chef);
        Post post = service.create(alice, "Personne", "<p>x</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }
}
