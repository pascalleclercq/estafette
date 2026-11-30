package org.estafette.facebook;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** La page Facebook connectée depuis l'interface (une seule ligne, id = 1). */
@Entity
public class FacebookConnection {

    static final long SINGLETON_ID = 1L;
    static final int TOKEN_COLUMN_LENGTH = 1000;

    @Id
    private Long id = SINGLETON_ID;

    @Column(nullable = false)
    private String pageId;

    @Column(nullable = false)
    private String pageName;

    /** Jeton de Page (sans expiration), CHIFFRÉ par {@link TokenCipher}. Ne jamais l'afficher ni le journaliser. */
    @Column(nullable = false, length = TOKEN_COLUMN_LENGTH)
    private String pageAccessToken;

    private Instant connectedAt;

    private String connectedBy;

    protected FacebookConnection() {
    }

    public FacebookConnection(String pageId, String pageName, String pageAccessToken, String connectedBy) {
        this.pageId = pageId;
        this.pageName = pageName;
        this.pageAccessToken = pageAccessToken;
        this.connectedBy = connectedBy;
        this.connectedAt = Instant.now();
    }

    public String getPageId() { return pageId; }
    public String getPageName() { return pageName; }
    public String getPageAccessToken() { return pageAccessToken; }
    void setPageAccessToken(String pageAccessToken) { this.pageAccessToken = pageAccessToken; }
    public Instant getConnectedAt() { return connectedAt; }
    public String getConnectedBy() { return connectedBy; }
}
