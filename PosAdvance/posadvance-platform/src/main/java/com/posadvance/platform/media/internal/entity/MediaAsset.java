package com.posadvance.platform.media.internal.entity;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Sổ đăng ký media của module media (bảng media_schema.media_asset,
 * V5_140). Mỗi ảnh upload qua hệ thống có một dòng truy vết được:
 * public_id sinh ngay tại TX1 trước khi gọi provider, trạng thái
 * UPLOADING -&gt; UNATTACHED -&gt; ATTACHED hoặc FAILED.
 * merchant_id là tham chiếu mềm, không FK xuyên module.
 */
@Entity
@Table(name = "media_asset", schema = "media_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MediaAsset {

    public static final String DOMAIN_SYSTEM = "SYSTEM";
    public static final String DOMAIN_MERCHANT = "MERCHANT";

    public static final String STATUS_UPLOADING = "UPLOADING";
    public static final String STATUS_UNATTACHED = "UNATTACHED";
    public static final String STATUS_ATTACHED = "ATTACHED";
    public static final String STATUS_FAILED = "FAILED";

    @Id
    @Column(name = "id")
    private String id;

    /** Bất biến suốt vòng đời dòng, kể cả khi thu hồi UPLOADING treo. */
    @Column(name = "public_id", nullable = false, length = 512, unique = true)
    private String publicId;

    /** SYSTEM hoặc MERCHANT (CHECK ở DB). */
    @Column(name = "domain", nullable = false, length = 16)
    private String domain;

    /** Null với SYSTEM, bắt buộc với MERCHANT (CHECK ở DB). */
    @Column(name = "merchant_id")
    private String merchantId;

    @Column(name = "actor_membership_id", nullable = false)
    private String actorMembershipId;

    @Column(name = "idempotency_key", length = 128)
    private String idempotencyKey;

    /** SHA-256 hex của nội dung file. */
    @Column(name = "request_fingerprint", nullable = false, length = 64)
    private String requestFingerprint;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "secure_url", length = 1024)
    private String secureUrl;

    /** Từ magic bytes, không tin Content-Type client. */
    @Column(name = "mime_type", nullable = false, length = 64)
    private String mimeType;

    @Column(name = "byte_size", nullable = false)
    private long byteSize;

    /** TX1: kích thước header; TX2: kích thước cuối cùng đã lưu. */
    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @Column(name = "attached_entity_type", length = 64)
    private String attachedEntityType;

    @Column(name = "attached_entity_id")
    private String attachedEntityId;

    @Column(name = "attached_at")
    private OffsetDateTime attachedAt;

    /** Token lần thử đang giữ dòng; TX2 chỉ cập nhật khi khớp. */
    @Column(name = "claim_token", nullable = false)
    private String claimToken;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "last_attempt_at", nullable = false)
    private OffsetDateTime lastAttemptAt;

    @Column(name = "failure_code", length = 64)
    private String failureCode;

    @Column(name = "correlation_id", nullable = false)
    private String correlationId;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;
}
