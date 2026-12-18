package com.posadvance.platform.membership.internal.accountstatus;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.entity.Membership;

/**
 * Phân biệt khóa bởi admin với INACTIVE vòng đời thường và mã lỗi trạng
 * thái tài khoản dùng chung cho identity resolve / MemberContext.
 * Khóa = INACTIVE + status_origin ADMIN_LOCK; đình chỉ = SUSPENDED kèm
 * suspended_until. INACTIVE/LIFECYCLE vẫn theo đường tự kích hoạt lại cũ
 * (invitation WORK_ENDED, onboarding, allowInactiveOwner).
 */
public final class AccountStatusGuard {

    public static final String ORIGIN_ADMIN_LOCK = "ADMIN_LOCK";
    public static final String ORIGIN_LIFECYCLE = "LIFECYCLE";
    public static final String ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    public static final String ACCOUNT_SUSPENDED = "ACCOUNT_SUSPENDED";

    private AccountStatusGuard() {
    }

    public static boolean isAdminLocked(Membership member) {
        return member != null && "INACTIVE".equals(member.status())
                && ORIGIN_ADMIN_LOCK.equals(member.statusOrigin());
    }

    public static boolean isAdminLocked(String status, String statusOrigin) {
        return "INACTIVE".equals(status) && ORIGIN_ADMIN_LOCK.equals(statusOrigin);
    }

    /** Đình chỉ đã tới mốc hết hạn (lazy expiry được phép chuyển ACTIVE). */
    public static boolean suspensionDue(Membership member, Instant now) {
        return member != null && "SUSPENDED".equals(member.status())
                && member.suspendedUntil() != null && !member.suspendedUntil().isAfter(now);
    }

    public static BusinessException accountLocked() {
        return new BusinessException(ACCOUNT_LOCKED, HttpStatus.FORBIDDEN, ACCOUNT_LOCKED);
    }

    public static BusinessException accountSuspended(Instant suspendedUntil) {
        Map<String, Object> details = suspendedUntil == null ? Map.of()
                : Map.of("suspendedUntil", suspendedUntil.toString());
        return new BusinessException(ACCOUNT_SUSPENDED, HttpStatus.FORBIDDEN, ACCOUNT_SUSPENDED, details);
    }

    /**
     * Ném lỗi phân biệt khóa/đình chỉ nếu member đang ở hai trạng thái đó;
     * trạng thái khác (ACTIVE, INACTIVE vòng đời) không ném ở đây để caller
     * giữ nguyên mã lỗi cũ của mình.
     */
    public static void requireNotLockedOrSuspended(Membership member) {
        if (isAdminLocked(member)) {
            throw accountLocked();
        }
        if (member != null && "SUSPENDED".equals(member.status())) {
            throw accountSuspended(member.suspendedUntil());
        }
    }
}
