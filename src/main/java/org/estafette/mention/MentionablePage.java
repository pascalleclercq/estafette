package org.estafette.mention;

import java.time.Instant;

import jakarta.persistence.*;

/**
 * A Facebook Page from the directory: partner, town hall, organization… that is often mentioned.
 * In the editor, "@" + the start of the name suggests Pages from the directory.
 */
@Entity
public class MentionablePage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Name as it will appear in the text. */
    @Column(nullable = false, length = 150)
    private String name;

    /** Address of the Page (https://www.facebook.com/…), to find it and tag it by hand. */
    @Column(length = 300)
    private String url;

    /** Numeric ID of the Page: only needed for real tags ("Page Mentioning" approved by Meta). */
    @Column(length = 30)
    private String pageId;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    protected MentionablePage() {
    }

    public MentionablePage(String name, String url, String pageId) {
        this.name = name;
        this.url = url;
        this.pageId = pageId;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getPageId() { return pageId; }
    public void setPageId(String pageId) { this.pageId = pageId; }
    public Instant getCreatedAt() { return createdAt; }
}
