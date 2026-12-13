package com.posadvance.platform.admin.internal.persistence.repository;

import com.posadvance.platform.admin.internal.persistence.entity.AdminAuditEventEntity;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Đọc audit do chính module admin sở hữu (bảng {@code admin_audit_event}).
 * Audit của module khác không đọc trực tiếp tại đây; module sở hữu phải cấp
 * adapter qua {@code PlatformAuditPort} (chưa có adapter thì fail-closed).
 */
public interface AdminAuditEventRepository extends JpaRepository<AdminAuditEventEntity, UUID> {

    /**
     * Lọc tùy chọn theo loại sự kiện/đích/actor/khoảng thời gian; tham số null
     * nghĩa là không lọc theo tiêu chí đó. Sắp xếp ổn định mới nhất trước
     * (createdAt, id) để phân trang không trùng/thiếu bản ghi khi trùng giờ.
     * Khoảng thời gian nửa mở [from, to).
     */
    @Query("""
            SELECT e FROM AdminAuditEventEntity e
            WHERE (:eventType IS NULL OR e.eventType = :eventType)
              AND (:targetType IS NULL OR e.targetType = :targetType)
              AND (:targetId IS NULL OR e.targetId = :targetId)
              AND (:actorMembershipId IS NULL OR e.actorMembershipId = :actorMembershipId)
              AND (:from IS NULL OR e.createdAt >= :from)
              AND (:to IS NULL OR e.createdAt < :to)
            ORDER BY e.createdAt DESC, e.id DESC
            """)
    Page<AdminAuditEventEntity> search(@Param("eventType") String eventType,
            @Param("targetType") String targetType,
            @Param("targetId") String targetId,
            @Param("actorMembershipId") UUID actorMembershipId,
            @Param("from") Instant from,
            @Param("to") Instant to,
            Pageable pageable);
}
