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

    /** Internal title, not published: used to find the post in lists. */
    @Column(nullable = false, length = 200)
    private String title;

    /** Editor content (sanitized HTML). Converted to text at publication time. */
    // Explicit long text, without @Lob (which produced an oid "large object" on PostgreSQL), and with a
    // length (without it, MariaDB creates a 255-byte TINYTEXT): TEXT (PostgreSQL), MEDIUMTEXT (MariaDB).
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false, length = 1_000_000)
    private String contentHtml = "";

    /** Attached images (image names), in display order. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "post_image", joinColumns = @JoinColumn(name = "post_id"))
    @OrderColumn(name = "position")
    @Column(name = "file", nullable = false)
    private List<String> images = new ArrayList<>();

    /** Old column (a single image): moved to {@link #images} at startup, see ImageMigration. */
    @Column(name = "image_file")
    private String legacyImageFile;

    // varchar without a CHECK constraint: adding a status does not break an existing database (ddl-auto=update)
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
     * Publication date: the author's wish as long as the post is not approved,
     * the date confirmed by the administrator when the status is {@link PostStatus#SCHEDULED}.
     */
    private Instant scheduledAt;

    protected Post() {
    }

    public Post(AppUser author) {
        this.author = author;
        this.createdAt = Instant.now();
        this.updatedAt = createdAt;
    }

    /** URL of the post on Facebook (id in {page}_{post} format). */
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
