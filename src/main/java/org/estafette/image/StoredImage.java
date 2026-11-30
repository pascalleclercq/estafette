package org.estafette.image;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Une image stockée en base : BYTEA (PostgreSQL), LONGBLOB (MariaDB), VARBINARY long (H2). */
@Entity
@Table(name = "stored_image")
public class StoredImage {

    @Id
    @Column(length = 64)
    private String name;

    @Column(nullable = false, length = 50)
    private String contentType;

    @Column(nullable = false)
    private long size;

    // Binaire long explicite, sans @Lob (qui donnait un « large object » oid sur PostgreSQL), et avec une
    // longueur > 16 Mo (sans elle, MariaDB crée un TINYBLOB de 255 octets) : BYTEA (PostgreSQL), LONGBLOB (MariaDB).
    @JdbcTypeCode(SqlTypes.LONG32VARBINARY)
    @Column(nullable = false, length = 20_000_000)
    private byte[] data;

    private Instant createdAt;

    protected StoredImage() {
    }

    public StoredImage(String name, String contentType, byte[] data) {
        this.name = name;
        this.contentType = contentType;
        this.data = data;
        this.size = data.length;
        this.createdAt = Instant.now();
    }

    public String getName() { return name; }
    public String getContentType() { return contentType; }
    public long getSize() { return size; }
    public byte[] getData() { return data; }
}
