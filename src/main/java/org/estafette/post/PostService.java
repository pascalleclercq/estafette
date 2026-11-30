package org.estafette.post;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.estafette.facebook.FacebookPublisher;
import org.estafette.image.ImageData;
import org.estafette.image.ImageStorage;
import org.estafette.mail.AdminNotifier;
import org.estafette.facebook.PublishException;
import org.estafette.text.FacebookTextConverter;
import org.estafette.text.HtmlSanitizer;
import org.estafette.user.AppUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Workflow rules:
 * <pre>
 *  DRAFT ──submit──▶ SUBMITTED ──approve──────────────▶ PUBLISHED
 *    ▲                 │  │  │                     ▲      ▲
 *    └── REJECTED ◀────┘  │  └─schedule─▶ SCHEDULED ──(time reached)
 *     (refusal + comment) │       │ cancel → SUBMITTED
 *                         └──(Facebook error)──▶ FAILED ──retry / reschedule
 * </pre>
 */
@Service
public class PostService {

    private static final Logger log = LoggerFactory.getLogger(PostService.class);

    private final PostRepository posts;
    private final ImageStorage images;
    private final HtmlSanitizer sanitizer;
    private final FacebookTextConverter converter;
    private final FacebookPublisher publisher;
    private final Duration maxDelay;
    private final int maxImages;
    private final AdminNotifier notifier;

    public PostService(PostRepository posts, ImageStorage images, HtmlSanitizer sanitizer,
                       FacebookTextConverter converter, FacebookPublisher publisher, AdminNotifier notifier,
                       @Value("${app.scheduler.max-delay:PT2H}") Duration maxDelay,
                       @Value("${app.max-images:10}") int maxImages) {
        this.maxImages = maxImages;
        this.notifier = notifier;
        this.posts = posts;
        this.images = images;
        this.sanitizer = sanitizer;
        this.converter = converter;
        this.publisher = publisher;
        this.maxDelay = maxDelay;
    }

    // --- Reading ---

    public Post get(Long id, AppUser user) {
        Post post = posts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!canView(post, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return post;
    }

    public List<Post> listFor(AppUser user) {
        return user.isAdmin() ? posts.findAllByOrderByUpdatedAtDesc() : posts.findByAuthorOrderByUpdatedAtDesc(user);
    }

    public List<Post> reviewQueue() {
        return posts.findByStatusInOrderBySubmittedAtAsc(EnumSet.of(PostStatus.SUBMITTED, PostStatus.FAILED));
    }

    public List<Post> scheduled() {
        return posts.findByStatusOrderByScheduledAtAsc(PostStatus.SCHEDULED);
    }

    public long pendingCount() {
        return posts.countByStatus(PostStatus.SUBMITTED);
    }

    public String facebookText(Post post) {
        return converter.convert(post.getContentHtml());
    }

    // --- Permissions ---

    public boolean canView(Post post, AppUser user) {
        return user.isAdmin() || isAuthor(post, user);
    }

    public boolean canEdit(Post post, AppUser user) {
        if (user.isAdmin()) {
            return post.getStatus() != PostStatus.PUBLISHED;
        }
        return isAuthor(post, user) && (post.getStatus() == PostStatus.DRAFT || post.getStatus() == PostStatus.REJECTED);
    }

    public boolean canSubmit(Post post, AppUser user) {
        return isAuthor(post, user) && (post.getStatus() == PostStatus.DRAFT || post.getStatus() == PostStatus.REJECTED);
    }

    public boolean canReview(Post post, AppUser user) {
        return user.isAdmin() && (post.getStatus() == PostStatus.SUBMITTED || post.getStatus() == PostStatus.FAILED);
    }

    public boolean canUnschedule(Post post, AppUser user) {
        return user.isAdmin() && post.getStatus() == PostStatus.SCHEDULED;
    }

    public boolean canDelete(Post post, AppUser user) {
        return user.isAdmin() || canEdit(post, user);
    }

    private static boolean isAuthor(Post post, AppUser user) {
        return post.getAuthor().getId().equals(user.getId());
    }

    // --- Writing ---

    public int getMaxImages() {
        return maxImages;
    }

    /** @param wishedAt publication date wished by the author (optional) */
    public Post create(AppUser author, String title, String html, ImageChanges imageChanges, Instant wishedAt) {
        Post post = new Post(author);
        apply(post, title, html, imageChanges, wishedAt);
        return posts.save(post);
    }

    public Post update(Long id, AppUser user, String title, String html, ImageChanges imageChanges, Instant wishedAt) {
        Post post = get(id, user);
        require(canEdit(post, user), "Cette publication ne peut plus être modifiée.");
        apply(post, title, html, imageChanges, wishedAt);
        return posts.save(post);
    }

    private void apply(Post post, String title, String html, ImageChanges changes, Instant wishedAt) {
        List<String> list = post.getImages();
        List<String> removed = changes.removed().stream().filter(list::contains).toList();
        int total = list.size() - removed.size() + changes.added().size();
        if (total > maxImages) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Une publication peut contenir au plus " + maxImages + " images (" + total + " demandées).");
        }
        post.setTitle(title == null || title.isBlank() ? "Sans titre" : title.strip());
        post.setContentHtml(sanitizer.sanitize(html));
        removed.forEach(name -> {
            list.remove(name);
            images.delete(name);
        });
        changes.added().forEach(file -> list.add(images.store(file)));
        if (changes.cover() != null && list.remove(changes.cover())) {
            list.addFirst(changes.cover());
        }
        // once scheduled, the date is changed through "cancel / reschedule", not from the editor
        if (post.getStatus() != PostStatus.SCHEDULED) {
            post.setScheduledAt(wishedAt == null ? null : wishedAt.truncatedTo(ChronoUnit.MINUTES));
        }
        post.setUpdatedAt(Instant.now());
    }

    public void submit(Long id, AppUser user) {
        Post post = get(id, user);
        require(canSubmit(post, user), "Cette publication ne peut pas être soumise.");
        validatePublishable(post);
        require(post.getScheduledAt() == null || post.getScheduledAt().isAfter(Instant.now()),
            "La date de publication souhaitée est déjà passée : modifiez-la ou videz-la.");
        post.setStatus(PostStatus.SUBMITTED);
        post.setSubmittedAt(Instant.now());
        post.setReviewComment(null);
        posts.save(post);
        notifier.postSubmitted(post, facebookText(post));
    }

    public void delete(Long id, AppUser user) {
        Post post = get(id, user);
        require(canDelete(post, user), "Vous ne pouvez pas supprimer cette publication.");
        post.getImages().forEach(images::delete);
        posts.delete(post);
    }

    // --- Review (administrator) ---

    public void reject(Long id, AppUser admin, String comment) {
        Post post = get(id, admin);
        require(canReview(post, admin), "Cette publication n'est pas en attente de validation.");
        require(comment != null && !comment.isBlank(), "Merci d'indiquer au rédacteur ce qu'il faut corriger.");
        post.setStatus(PostStatus.REJECTED);
        post.setReviewer(admin);
        post.setReviewComment(comment.strip());
        post.setUpdatedAt(Instant.now());
        posts.save(post);
    }

    /** Approves and publishes to Facebook immediately. */
    public void approveAndPublish(Long id, AppUser admin) {
        Post post = get(id, admin);
        require(canReview(post, admin), "Cette publication n'est pas en attente de validation.");
        validatePublishable(post);
        post.setReviewer(admin);
        posts.save(post);
        publish(id, EnumSet.of(PostStatus.SUBMITTED, PostStatus.FAILED));
    }

    /** Approves and schedules the post: it will go out automatically at {@code when}. */
    public void approveAndSchedule(Long id, AppUser admin, Instant when) {
        Post post = get(id, admin);
        require(canReview(post, admin), "Cette publication n'est pas en attente de validation.");
        validatePublishable(post);
        require(when != null, "Indiquez la date et l'heure de publication.");
        require(when.isAfter(Instant.now().plusSeconds(60)), "La date de publication doit être dans le futur.");
        post.setStatus(PostStatus.SCHEDULED);
        post.setReviewer(admin);
        post.setScheduledAt(when.truncatedTo(ChronoUnit.MINUTES));
        post.setPublishError(null);
        post.setUpdatedAt(Instant.now());
        posts.save(post);
        forgetNext();
    }

    /** Cancels the schedule: the post goes back to "awaiting review". */
    public synchronized void unschedule(Long id, AppUser admin) {
        Post post = get(id, admin);
        require(canUnschedule(post, admin), "Cette publication n'est pas programmée (elle vient peut-être d'être publiée).");
        post.setStatus(PostStatus.SUBMITTED);
        post.setUpdatedAt(Instant.now());
        posts.save(post);
    }

    /**
     * Publishes the scheduled posts whose time has come (called every minute).
     * If the application was stopped and the delay exceeds {@code app.scheduler.max-delay},
     * the post is not sent (the information may be stale): it is marked as failed
     * and an administrator decides.
     */
    public void publishDue(Instant now) {
        if (!mayBeDue(now)) {
            return;   // nothing due: no query, the database can scale to zero
        }
        for (Post due : posts.findByStatusAndScheduledAtLessThanEqual(PostStatus.SCHEDULED, now)) {
            try {
                Duration late = Duration.between(due.getScheduledAt(), now);
                Post result;
                if (late.compareTo(maxDelay) > 0) {
                    result = markLate(due.getId(), late);
                } else {
                    log.info("Scheduled post #{} \"{}\"", due.getId(), due.getTitle());
                    result = publish(due.getId(), EnumSet.of(PostStatus.SCHEDULED));
                }
                if (result != null && result.getStatus() == PostStatus.FAILED) {
                    notifier.scheduledPublicationFailed(result); // nobody is watching the screen at that moment
                }
            } catch (ResponseStatusException e) {
                // deleted or cancelled by an administrator in the meantime: nothing to do
                log.info("Scheduled post #{} skipped: {}", due.getId(), e.getReason());
            }
        }
        rememberNext(now);
    }

    // --- Next due time, kept in memory ---
    // "Serverless" databases (Koyeb, Neon…) suspend a few minutes after the last query and bill the time
    // they are awake: querying the database every minute would keep it awake all the time.
    // So it is only queried when a post is due, after a post is scheduled, and once a day
    // (safety net, for instance if another instance scheduled a post during a redeployment).

    private static final Duration RECHECK = Duration.ofHours(24);
    /** null: unknown, to be read from the database; empty: no scheduled post. */
    private Optional<Instant> nextDue;
    private Instant lastLookup;

    private synchronized boolean mayBeDue(Instant now) {
        if (nextDue == null || lastLookup == null || now.isBefore(lastLookup)   // clock went backwards
            || !now.isBefore(lastLookup.plus(RECHECK))) {
            return true;
        }
        return nextDue.isPresent() && !now.isBefore(nextDue.get());
    }

    private synchronized void rememberNext(Instant now) {
        nextDue = posts.findFirstByStatusOrderByScheduledAtAsc(PostStatus.SCHEDULED).map(Post::getScheduledAt);
        lastLookup = now;
        log.debug("Next scheduled post: {}", nextDue.map(Instant::toString).orElse("none"));
    }

    /** Called AFTER a schedule is saved: the next run will read the database again. */
    private synchronized void forgetNext() {
        nextDue = null;
    }

    private synchronized Post markLate(Long id, Duration late) {
        Post post = posts.findById(id).orElse(null);
        if (post == null || post.getStatus() != PostStatus.SCHEDULED) {
            return null;
        }
        post.setStatus(PostStatus.FAILED);
        post.setPublishError("Non publiée : l'heure prévue est dépassée de " + format(late)
            + " (application arrêtée ?). Publiez-la maintenant ou reprogrammez-la.");
        post.setUpdatedAt(Instant.now());
        log.warn("Scheduled post #{} not sent: {} late", id, late);
        return posts.save(post);
    }

    /**
     * Actual sending. {@code synchronized} + re-reading the status: a double click, or a click at the
     * same time as the scheduler, cannot publish twice (single-instance application).
     */
    private synchronized Post publish(Long id, EnumSet<PostStatus> allowedFrom) {
        Post post = posts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        require(allowedFrom.contains(post.getStatus()), "Cette publication a déjà été traitée.");
        try {
            String fbId = publisher.publish(facebookText(post), loadImages(post));
            post.setStatus(PostStatus.PUBLISHED);
            post.setFacebookPostId(fbId);
            post.setPublishedAt(Instant.now());
            post.setPublishError(null);
        } catch (PublishException e) {
            post.setStatus(PostStatus.FAILED);
            post.setPublishError(e.getMessage());
        }
        post.setUpdatedAt(Instant.now());
        return posts.save(post);
    }

    private java.util.List<ImageData> loadImages(Post post) {
        return post.getImages().stream()
            .map(name -> images.load(name).orElseThrow(() -> new PublishException(
                "Image introuvable (« " + name + " ») : retirez-la ou remplacez-la, puis réessayez.")))
            .toList();
    }

    private void validatePublishable(Post post) {
        String text = facebookText(post);
        require(!text.isBlank() || post.hasImages(), "La publication est vide.");
        require(text.length() <= FacebookTextConverter.MAX_LENGTH,
            "Le texte dépasse la limite Facebook de " + FacebookTextConverter.MAX_LENGTH + " caractères.");
    }

    private static String format(Duration d) {
        long h = d.toHours();
        return h >= 1 ? h + " h " + d.toMinutesPart() + " min" : d.toMinutes() + " min";
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }
}
