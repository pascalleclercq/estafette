package org.estafette.mention;

import java.time.Instant;

import jakarta.persistence.*;

/**
 * Page Facebook du carnet : partenaire, mairie, association… que l'on mentionne souvent.
 * Dans l'éditeur, « @ » + début du nom propose les pages du carnet.
 */
@Entity
public class MentionablePage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Nom tel qu'il apparaîtra dans le texte. */
    @Column(nullable = false, length = 150)
    private String name;

    /** Adresse de la page (https://www.facebook.com/…), pour la retrouver et la taguer à la main. */
    @Column(length = 300)
    private String url;

    /** Identifiant numérique de la page : nécessaire seulement pour les vrais tags (« Page Mentioning » validé par Meta). */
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
