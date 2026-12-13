package com.posadvance.platform.admin.internal.application;

import com.posadvance.platform.admin.api.AdminContracts.*;
import com.posadvance.platform.admin.internal.persistence.repository.AdminAuditEventRepository;
import com.posadvance.platform.admin.internal.web.ApiProblem;

import lombok.AllArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;

/**
 * Đọc audit hệ thống do module admin sở hữu ({@code admin_audit_event}).
 * Caller (controller) phải qua {@link SystemAccessGuard} với permission hệ
 * thống trước khi gọi; service này không tự cấp quyền và không đọc bảng của
 * module khác.
 */
@Service
@AllArgsConstructor
public class LocalAdminAuditService {
    private final AdminAuditEventRepository repository;

    /** Tiêu chí lọc tùy chọn; trường null/rỗng nghĩa là không lọc. */
    public record AuditFilter(String eventType, String targetType, String targetId,
            UUID actorMembershipId, Instant from, Instant to) {
    }

    public Page<AuditView> list(int limit, int offset) {
        return search(new AuditFilter(null, null, null, null, null, null), limit, offset);
    }

    @Transactional(readOnly = true)
    public Page<AuditView> search(AuditFilter filter, int limit, int offset) {
        // Quy ước phân trang ổn định hiện hữu: limit 1..100, offset là bội của limit.
        if (limit < 1 || limit > 100 || offset < 0 || offset % limit != 0)
            throw ApiProblem.bad("Invalid pagination");
        AuditFilter f = filter == null
                ? new AuditFilter(null, null, null, null, null, null) : filter;
        if (f.from() != null && f.to() != null && !f.from().isBefore(f.to()))
            throw ApiProblem.bad("from must be before to");
        var entries = repository.search(blankToNull(f.eventType(), 96), blankToNull(f.targetType(), 64),
                blankToNull(f.targetId(), 128), f.actorMembershipId(), f.from(), f.to(),
                PageRequest.of(offset / limit, limit));
        // Tổng số theo đúng tiêu chí lọc, từ cùng truy vấn phân trang.
        return new Page<>(entries.getContent().stream().map(x -> new AuditView(x.getId(), x.getEventType(),
                x.getActorUserId(), x.getTargetType(), x.getTargetId(), x.getReason(), x.getCreatedAt())).toList(),
                entries.getTotalElements(), limit, offset);
    }

    private static String blankToNull(String value, int maxLength) {
        if (value == null || value.isBlank())
            return null;
        String trimmed = value.trim();
        if (trimmed.length() > maxLength)
            throw ApiProblem.bad("Filter value too long");
        return trimmed;
    }
}
