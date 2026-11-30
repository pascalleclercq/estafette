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
 * Règles du workflow :
 * <pre>
 *  BROUILLON ──soumettre──▶ EN ATTENTE ──valider──────────────▶ PUBLIÉE
 *      ▲                     │  │  │                      ▲      ▲
 *      └── À RETRAVAILLER ◀──┘  │  └─programmer─▶ PROGRAMMÉE ──(heure atteinte)
 *          (refus + commentaire)│        │ annuler → EN ATTENTE
 *                               └──(erreur FB)──▶ ÉCHEC ──réessayer / reprogrammer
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

    // --- Lecture ---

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

    // --- Droits ---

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

    // --- Rédaction ---

    /** @param wishedAt date de publication souhaitée par l'auteur (facultative) */
    public int getMaxImages() {
        return maxImages;
    }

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
        // une fois programmée, la date se change via « annuler / reprogrammer », pas depuis l'éditeur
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

    // --- Validation (administrateur) ---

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

    /** Valide et publie immédiatement sur Facebook. */
    public void approveAndPublish(Long id, AppUser admin) {
        Post post = get(id, admin);
        require(canReview(post, admin), "Cette publication n'est pas en attente de validation.");
        validatePublishable(post);
        post.setReviewer(admin);
        posts.save(post);
        publish(id, EnumSet.of(PostStatus.SUBMITTED, PostStatus.FAILED));
    }

    /** Valide et programme la publication : elle partira automatiquement à {@code when}. */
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

    /** Annule la programmation : la publication revient « en attente de validation ». */
    public synchronized void unschedule(Long id, AppUser admin) {
        Post post = get(id, admin);
        require(canUnschedule(post, admin), "Cette publication n'est pas programmée (elle vient peut-être d'être publiée).");
        post.setStatus(PostStatus.SUBMITTED);
        post.setUpdatedAt(Instant.now());
        posts.save(post);
    }

    /**
     * Publie les publications programmées dont l'heure est atteinte (appelé chaque minute).
     * Si l'application était arrêtée et que le retard dépasse {@code app.scheduler.max-delay},
     * la publication n'est pas envoyée (l'information est peut-être périmée) : elle passe en échec
     * et un administrateur décide.
     */
    public void publishDue(Instant now) {
        if (!mayBeDue(now)) {
            return;   // rien d'échu : pas de requête, la base peut se mettre en veille
        }
        for (Post due : posts.findByStatusAndScheduledAtLessThanEqual(PostStatus.SCHEDULED, now)) {
            try {
                Duration late = Duration.between(due.getScheduledAt(), now);
                Post result;
                if (late.compareTo(maxDelay) > 0) {
                    result = markLate(due.getId(), late);
                } else {
                    log.info("Publication programmée n°{} « {} »", due.getId(), due.getTitle());
                    result = publish(due.getId(), EnumSet.of(PostStatus.SCHEDULED));
                }
                if (result != null && result.getStatus() == PostStatus.FAILED) {
                    notifier.scheduledPublicationFailed(result); // personne ne regarde l'écran à ce moment-là
                }
            } catch (ResponseStatusException e) {
                // supprimée ou annulée entre-temps par un administrateur : rien à faire
                log.info("Publication programmée n°{} ignorée : {}", due.getId(), e.getReason());
            }
        }
        rememberNext(now);
    }

    // --- Prochaine échéance, gardée en mémoire ---
    // Les bases « serverless » (Koyeb, Neon…) se mettent en veille quelques minutes après la dernière requête et
    // facturent le temps d'éveil : interroger la base chaque minute la garderait éveillée en permanence.
    // On ne la consulte donc que lorsqu'une publication est échue, après une programmation, et une fois par jour
    // (filet de sécurité, par exemple si une autre instance a programmé pendant un redéploiement).

    private static final Duration RECHECK = Duration.ofHours(24);
    /** null : inconnue, à relire en base ; vide : aucune publication programmée. */
    private Optional<Instant> nextDue;
    private Instant lastLookup;

    private synchronized boolean mayBeDue(Instant now) {
        if (nextDue == null || lastLookup == null || now.isBefore(lastLookup)   // horloge revenue en arrière
            || !now.isBefore(lastLookup.plus(RECHECK))) {
            return true;
        }
        return nextDue.isPresent() && !now.isBefore(nextDue.get());
    }

    private synchronized void rememberNext(Instant now) {
        nextDue = posts.findFirstByStatusOrderByScheduledAtAsc(PostStatus.SCHEDULED).map(Post::getScheduledAt);
        lastLookup = now;
        log.debug("Prochaine publication programmée : {}", nextDue.map(Instant::toString).orElse("aucune"));
    }

    /** Appelé APRÈS l'enregistrement d'une programmation : le prochain passage relira la base. */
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
        log.warn("Publication programmée n°{} non envoyée : retard de {}", id, late);
        return posts.save(post);
    }

    /**
     * Envoi effectif. {@code synchronized} + relecture du statut : un double clic, ou un clic
     * simultané avec le planificateur, ne peut pas publier deux fois (application mono-instance).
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
