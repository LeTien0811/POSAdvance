package com.posadvance.platform.document.internal.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.Instant;
import com.posadvance.platform.document.internal.enums.FileFormat;
import com.posadvance.platform.document.internal.enums.FilePurpose;
import com.posadvance.platform.document.internal.enums.FileStatus;
import com.posadvance.platform.document.internal.enums.OwnerScope;

@Entity
@Table(name = "document_file", schema = "document_schema")
@Getter
@Builder
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DocumentFile {
    @Id
    @Column(name = "file_id", nullable = false, updatable = false)
    private String fileId;

    @Column(name = "document_id", updatable = false)
    private String documentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "template_owner_scope", updatable = false)
    private OwnerScope templateOwnerScope;

    @Column(name = "template_owner_id", updatable = false)
    private String templateOwnerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "format", nullable = false, updatable = false)
    private FileFormat format;

    @Enumerated(EnumType.STRING)
    @Column(name = "purpose", nullable = false, updatable = false)
    private FilePurpose purpose;

    @Column(name = "storage_key", nullable = false, updatable = false)
    private String storageKey;

    @Column(name = "original_filename", updatable = false)
    private String originalFilename;

    @Column(name = "content_type", nullable = false, updatable = false)
    private String contentType;

    @Column(name = "byte_size")
    private Long byteSize;

    @Column(name = "sha256", length = 64)
    private String sha256;

    @Column(name = "snapshot_hash", updatable = false, length = 64)
    private String snapshotHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private FileStatus status;

    @Column(name = "created_by", updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "ready_at")
    private Instant readyAt;

    @Column(name = "expires_at", updatable = false)
    private Instant expiresAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}
