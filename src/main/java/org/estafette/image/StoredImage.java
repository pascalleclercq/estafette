package org.estafette.image;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** An image stored in the database: BYTEA (PostgreSQL), LONGBLOB (MariaDB), long VARBINARY (H2). */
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

    // Explicit long binary, without @Lob (which produced an oid "large object" on PostgreSQL), and with a
    // length > 16 MB (without it, MariaDB creates a 255-byte TINYBLOB): BYTEA (PostgreSQL), LONGBLOB (MariaDB).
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
