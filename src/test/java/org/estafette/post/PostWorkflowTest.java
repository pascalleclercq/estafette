package org.estafette.post;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.estafette.facebook.FacebookPublisher;
import org.estafette.image.ImageData;
import org.estafette.mail.AdminNotifier;
import org.estafette.facebook.PublishException;
import org.estafette.user.AppUser;
import org.estafette.user.AppUserRepository;
import org.estafette.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
class PostWorkflowTest {

    /** Fake Facebook: records messages, can simulate an outage. */
    static class FakePublisher implements FacebookPublisher {
        final List<String> published = new ArrayList<>();
        final List<Integer> imageCounts = new ArrayList<>();
        boolean fail;

        @Override
        public String publish(String message, List<ImageData> images) {
            if (fail) throw new PublishException("(#200) Permissions error");
            published.add(message);
            imageCounts.add(images.size());
            return "123_" + published.size();
        }

        @Override
        public boolean isLive() { return true; }
    }

    @TestConfiguration
    static class Config {
        @Bean @Primary
        FakePublisher fakePublisher() { return new FakePublisher(); }
    }

    @Autowired PostService service;
    @Autowired PostRepository posts;
    @Autowired AppUserRepository users;
    @Autowired FakePublisher facebook;
    @MockitoSpyBean AdminNotifier notifier;

    AppUser alice, bob, admin;

    @BeforeEach
    void setUp() {
        posts.deleteAll();
        users.deleteAll();
        facebook.published.clear();
        facebook.imageCounts.clear();
        facebook.fail = false;
        clearInvocations(notifier);
        alice = users.save(new AppUser("alice", "Alice", "{noop}x", Role.COLLABORATOR));
        bob = users.save(new AppUser("bob", "Bob", "{noop}x", Role.COLLABORATOR));
        admin = users.save(new AppUser("chef", "Chef", "{noop}x", Role.ADMIN));
    }

    @Test
    void draftSubmitRejectResubmitPublish() {
        Post post = service.create(alice, "Fête", "<p>Venez <strong>nombreux</strong></p>", ImageChanges.NONE, null);
        assertThat(post.getStatus()).isEqualTo(PostStatus.DRAFT);

        service.submit(post.getId(), alice);
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.SUBMITTED);
        assertThat(service.canEdit(reload(post), alice)).isFalse();

        service.reject(post.getId(), admin, "Ajoute la date");
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.REJECTED);
        assertThat(reload(post).getReviewComment()).isEqualTo("Ajoute la date");

        service.update(post.getId(), alice, "Fête", "<p>Venez le 21 juin</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);
        service.approveAndPublish(post.getId(), admin);

        Post published = reload(post);
        assertThat(published.getStatus()).isEqualTo(PostStatus.PUBLISHED);
        assertThat(published.getFacebookPostId()).isEqualTo("123_1");
        assertThat(facebook.published).containsExactly("Venez le 21 juin");
        assertThatThrownBy(() -> service.approveAndPublish(post.getId(), admin))
            .isInstanceOf(ResponseStatusException.class);
        assertThat(facebook.published).hasSize(1);
    }

    @Test
    void facebookErrorKeepsPostRetryable() {
        Post post = service.create(alice, "Info", "<p>Hello</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);

        facebook.fail = true;
        service.approveAndPublish(post.getId(), admin);
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.FAILED);
        assertThat(reload(post).getPublishError()).contains("Permissions error");

        facebook.fail = false;
        service.approveAndPublish(post.getId(), admin);
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.PUBLISHED);
    }

    @Test
    void collaboratorsCannotPublishOrSeeOthersPosts() {
        Post post = service.create(alice, "Privé", "<p>Hello</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);

        assertThatThrownBy(() -> service.get(post.getId(), bob)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.approveAndPublish(post.getId(), alice)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.submit(service.create(alice, "Vide", "<p><br></p>", ImageChanges.NONE, null).getId(), alice))
            .isInstanceOf(ResponseStatusException.class);
        assertThat(facebook.published).isEmpty();
    }

    // --- Programmation ---

    @Test
    void scheduledPostIsPublishedWhenDueAndOnlyOnce() {
        Instant wished = Instant.now().plus(Duration.ofDays(2)).truncatedTo(ChronoUnit.MINUTES);
        Post post = service.create(alice, "Gala", "<p>Gala</p>", ImageChanges.NONE, wished);
        service.submit(post.getId(), alice);
        assertThat(reload(post).getScheduledAt()).isEqualTo(wished);

        Instant when = Instant.now().plus(Duration.ofHours(3)).truncatedTo(ChronoUnit.MINUTES);
        service.approveAndSchedule(post.getId(), admin, when);
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.SCHEDULED);
        assertThat(reload(post).getScheduledAt()).isEqualTo(when);

        service.publishDue(when.minusSeconds(1));            // not time yet
        assertThat(facebook.published).isEmpty();

        service.publishDue(when.plusSeconds(30));            // time reached
        service.publishDue(when.plusSeconds(90));            // next run: nothing more
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.PUBLISHED);
        assertThat(facebook.published).containsExactly("Gala");
    }

    @Test
    void schedulerDoesNotQueryTheDatabaseWhenNothingIsDue() {
        Instant t0 = Instant.now();
        service.publishDue(t0);                               // first read: nothing scheduled
        Post post = submitted("Plus tard");
        Instant when = Instant.now().plus(Duration.ofHours(2)).truncatedTo(ChronoUnit.MINUTES);
        service.approveAndSchedule(post.getId(), admin, when); // invalidates the memory

        // scheduled directly in the database, bypassing the service: invisible until the daily re-read
        Post sneaky = submitted("En douce");
        Post s = reload(sneaky);
        s.setStatus(PostStatus.SCHEDULED);
        s.setScheduledAt(when.minus(Duration.ofHours(1)));
        posts.save(s);

        service.publishDue(when.minus(Duration.ofMinutes(30))); // re-reads the database (invalidated): "En douce" is due
        assertThat(facebook.published).containsExactly("En douce");
        service.publishDue(when.minusSeconds(30));
        assertThat(facebook.published).containsExactly("En douce");
        service.publishDue(when.plusSeconds(30));
        assertThat(facebook.published).containsExactly("En douce", "Plus tard");
    }

    @Test
    void dailyRecheckFindsPostsScheduledOutsideTheService() {
        Instant t0 = Instant.now();
        service.publishDue(t0);                               // memory: nothing scheduled
        Post post = reload(submitted("Autre instance"));
        post.setStatus(PostStatus.SCHEDULED);
        post.setScheduledAt(t0.plus(Duration.ofHours(1)));
        posts.save(post);

        service.publishDue(t0.plus(Duration.ofHours(2)));     // memory says "nothing": no query
        assertThat(facebook.published).isEmpty();
        service.publishDue(t0.plus(Duration.ofHours(25)));    // daily re-read (too late: failed, not sent)
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.FAILED);
    }

    @Test
    void postLateWithinToleranceIsPublishedOnWakeUp() {
        Post post = submitted("Réveil");
        Instant when = Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MINUTES);
        service.approveAndSchedule(post.getId(), admin, when);

        service.publishDue(when.plus(Duration.ofMinutes(119)));   // app asleep for almost 2 h, woken up by a visit
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.PUBLISHED);
        verify(notifier, never()).scheduledPublicationFailed(any());
    }

    @Test
    void tooLatePostIsNotPublishedButFlaggedForAdmin() {
        Post post = submitted("Vieille info");
        Instant when = Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MINUTES);
        service.approveAndSchedule(post.getId(), admin, when);

        service.publishDue(when.plus(Duration.ofHours(5)));  // the app was stopped for 5 h
        assertThat(facebook.published).isEmpty();
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.FAILED);
        assertThat(reload(post).getPublishError()).contains("dépassée de 5 h");
        verify(notifier).scheduledPublicationFailed(argThat(p -> p.getId().equals(post.getId())));   // email to admins

        service.approveAndPublish(post.getId(), admin);    // the admin decides to publish anyway
        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.PUBLISHED);
    }

    @Test
    void unscheduleReturnsToQueueAndIsNotPublished() {
        Post post = submitted("Annulée");
        Instant when = Instant.now().plus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MINUTES);
        service.approveAndSchedule(post.getId(), admin, when);
        service.unschedule(post.getId(), admin);

        assertThat(reload(post).getStatus()).isEqualTo(PostStatus.SUBMITTED);
        service.publishDue(when.plusSeconds(30));
        assertThat(facebook.published).isEmpty();
    }

    @Test
    void schedulingRules() {
        Post post = submitted("Règles");
        assertThatThrownBy(() -> service.approveAndSchedule(post.getId(), admin, Instant.now().minusSeconds(60)))
            .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.approveAndSchedule(post.getId(), alice, Instant.now().plus(Duration.ofHours(1))))
            .isInstanceOf(ResponseStatusException.class);

        Post past = service.create(alice, "Passée", "<p>x</p>", ImageChanges.NONE, Instant.now().minusSeconds(60));
        assertThatThrownBy(() -> service.submit(past.getId(), alice))
            .isInstanceOf(ResponseStatusException.class)
            .hasMessageContaining("déjà passée");
    }

    private Post submitted(String text) {
        Post post = service.create(alice, text, "<p>" + text + "</p>", ImageChanges.NONE, null);
        service.submit(post.getId(), alice);
        return post;
    }

    private Post reload(Post post) {
        return posts.findById(post.getId()).orElseThrow();
    }
}
