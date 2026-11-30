package org.estafette.post;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.estafette.user.AppUser;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.*;

@Entity
public class Post {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Titre interne, non publié : sert à retrouver la publication dans les listes. */
    @Column(nullable = false, length = 200)
    private String title;

    /** Contenu de l'éditeur (HTML nettoyé). Converti en texte au moment de publier. */
    // Texte long explicite, sans @Lob (qui donnait un « large object » oid sur PostgreSQL), et avec une
    // longueur (sans elle, MariaDB crée un TINYTEXT de 255 octets) : TEXT (PostgreSQL), MEDIUMTEXT (MariaDB).
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false, length = 1_000_000)
    private String contentHtml = "";

    /** Images jointes (noms de fichiers dans le dossier d'upload), dans l'ordre d'affichage. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "post_image", joinColumns = @JoinColumn(name = "post_id"))
    @OrderColumn(name = "position")
    @Column(name = "file", nullable = false)
    private List<String> images = new ArrayList<>();

    /** Ancienne colonne (une seule image) : reprise dans {@link #images} au démarrage, voir ImageMigration. */
    @Column(name = "image_file")
    private String legacyImageFile;

    // varchar sans contrainte CHECK : ajouter un statut ne casse pas une base existante (ddl-auto=update)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(20)")
    private PostStatus status = PostStatus.DRAFT;

    @ManyToOne(optional = false)
    private AppUser author;

    @ManyToOne
    private AppUser reviewer;

    @Column(length = 2000)
    private String reviewComment;

    private String facebookPostId;

    @Column(length = 2000)
    private String publishError;

    private Instant createdAt;
    private Instant updatedAt;
    private Instant submittedAt;
    private Instant publishedAt;

    /**
     * Date de publication : souhait de l'auteur tant que la publication n'est pas validée,
     * date confirmée par l'administrateur quand le statut est {@link PostStatus#SCHEDULED}.
     */
    private Instant scheduledAt;

    protected Post() {
    }

    public Post(AppUser author) {
        this.author = author;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** URL de la publication sur Facebook (id au format {page}_{post}). */
    public String getFacebookUrl() {
        if (facebookPostId == null || facebookPostId.startsWith("simulation-")) {
            return null;
        }
        return "https://www.facebook.com/" + facebookPostId;
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getContentHtml() { return contentHtml; }
    public void setContentHtml(String contentHtml) { this.contentHtml = contentHtml; }
    public List<String> getImages() { return images; }
    public boolean hasImages() { return !images.isEmpty(); }
    String getLegacyImageFile() { return legacyImageFile; }
    void setLegacyImageFile(String legacyImageFile) { this.legacyImageFile = legacyImageFile; }
    public PostStatus getStatus() { return status; }
    public void setStatus(PostStatus status) { this.status = status; }
    public AppUser getAuthor() { return author; }
    public AppUser getReviewer() { return reviewer; }
    public void setReviewer(AppUser reviewer) { this.reviewer = reviewer; }
    public String getReviewComment() { return reviewComment; }
    public void setReviewComment(String reviewComment) { this.reviewComment = reviewComment; }
    public String getFacebookPostId() { return facebookPostId; }
    public void setFacebookPostId(String facebookPostId) { this.facebookPostId = facebookPostId; }
    public String getPublishError() { return publishError; }
    public void setPublishError(String publishError) { this.publishError = publishError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }
    public Instant getPublishedAt() { return publishedAt; }
    public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
    public Instant getScheduledAt() { return scheduledAt; }
    public void setScheduledAt(Instant scheduledAt) { this.scheduledAt = scheduledAt; }
}
