package com.posadvance.platform.membership.internal.service.working;

import com.posadvance.platform.common.exception.BusinessException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * Luật thuần của kỳ làm việc dùng chung cho danh bạ và mutation (commit 2):
 * trạng thái hiệu lực thời gian thực theo [workingStart, workingEnd) tại
 * múi giờ tổ chức đích, ranh giới sửa kỳ trực tiếp với gia hạn, và nhận diện
 * role Owner/SYSTEM_ADMIN được bảo vệ. Không truy cập DB để test trực tiếp.
 */
final class WorkingTermPolicy {

    private WorkingTermPolicy() {
    }

    /** Ngày hôm nay theo múi giờ của kỳ; múi giờ hỏng thì fail-closed. */
    static LocalDate todayIn(String timeZoneId) {
        try {
            return LocalDate.now(ZoneId.of(timeZoneId));
        } catch (DateTimeException | NullPointerException ex) {
            throw new BusinessException("WORKING_TIME_ZONE_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    /**
     * Trạng thái hiệu lực hiển thị: chỉ PENDING (Sắp bắt đầu), WORKING
     * (Đang làm việc), INACTIVE (Đã kết thúc). Scheduler chậm không làm
     * lệch hiển thị: chưa tới workingStart là PENDING, tới workingEnd
     * (mốc loại trừ) là INACTIVE kể cả workingStatus lưu vẫn WORKING.
     */
    static String effectiveStatus(String storedStatus, LocalDate start, LocalDate end, LocalDate today) {
        if ("INACTIVE".equals(storedStatus)) return "INACTIVE";
        if (today.isBefore(start)) return "PENDING";
        if (end != null && !today.isBefore(end)) return "INACTIVE";
        return "WORKING";
    }

    /** Cảnh báo quá hạn: kỳ lưu chưa INACTIVE nhưng đã qua workingEnd. */
    static boolean overdue(String storedStatus, LocalDate end, LocalDate today) {
        return !"INACTIVE".equals(storedStatus) && end != null && !today.isBefore(end);
    }

    static String effectiveStatusLabel(String effectiveStatus) {
        return switch (effectiveStatus == null ? "" : effectiveStatus) {
            case "PENDING" -> "Sắp bắt đầu";
            case "WORKING" -> "Đang làm việc";
            default -> "Đã kết thúc";
        };
    }

    /** Badge Membership tách khỏi badge kỳ; null khi tài khoản bình thường. */
    static String membershipBadgeLabel(String status, String statusReason, String statusOrigin) {
        if ("SUSPENDED".equals(status)) return "Đình chỉ";
        if ("INACTIVE".equals(status) && "ADMIN_LOCK".equals(statusOrigin)) return "Bị khóa";
        if ("INACTIVE".equals(status) && "MANAGER_SUSPENSION".equals(statusReason)) return "Đình chỉ";
        return null;
    }

    /**
     * Mã role Owner/SYSTEM_ADMIN được bảo vệ, cùng chuẩn hóa với cổng gán
     * role ở authorization (bỏ tiền tố ROLE_/V2_ lặp).
     */
    static boolean isProtectedRoleCode(String code) {
        if (code == null || code.isBlank()) return true;
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        while (normalized.startsWith("ROLE_") || normalized.startsWith("V2_")) {
            normalized = normalized.substring(normalized.startsWith("ROLE_") ? 5 : 3);
        }
        return switch (normalized) {
            case "OWNER", "MERCHANT_OWNER", "GROUP_OWNER", "BUSINESS_OWNER",
                    "SYSTEM_ADMIN", "PLATFORM_ADMIN", "SUPER_ADMIN", "SUPERADMIN", "ADMIN" -> true;
            default -> false;
        };
    }

    /** Cấp tổ chức để chặn tác động cấp trên: GROUP > MERCHANT/BUSINESS > STORE. */
    static int scopeRank(String scope) {
        return switch (scope == null ? "" : scope) {
            case "GROUP" -> 3;
            case "MERCHANT", "BUSINESS" -> 2;
            case "STORE" -> 1;
            default -> 0;
        };
    }

    /**
     * Ranh giới sửa kỳ trực tiếp (commit 2):
     * - Kỳ INACTIVE không sửa được.
     * - Kéo dài workingEnd hoặc đặt workingEnd thành null (không thời hạn)
     *   bị chặn 409, bắt buộc đơn gia hạn có xác nhận của member.
     * - PENDING được chỉnh ngày bắt đầu/kết thúc (kết thúc vẫn chỉ rút
     *   ngắn hoặc đặt hạn cho kỳ chưa có hạn), ngày bắt đầu không ở quá khứ.
     * - WORKING giữ nguyên ngày bắt đầu, chỉ rút ngắn ngày kết thúc và
     *   ngày kết thúc mới phải sau hôm nay (muốn dừng ngay dùng chấm dứt).
     * Trả trạng thái lưu mới sau sửa (PENDING/WORKING).
     */
    static String validateDirectTermEdit(String storedStatus, LocalDate oldStart, LocalDate oldEnd,
            LocalDate newStart, LocalDate newEnd, LocalDate today) {
        if ("INACTIVE".equals(storedStatus) || effectiveStatus(storedStatus, oldStart, oldEnd, today)
                .equals("INACTIVE")) {
            throw new BusinessException("Kỳ làm việc đã kết thúc nên không sửa trực tiếp được.",
                    HttpStatus.CONFLICT, "WORKING_STATE_INVALID");
        }
        if (newStart == null || (newEnd != null && !newEnd.isAfter(newStart))) {
            throw new BusinessException("WORKING_DATES_INVALID", HttpStatus.BAD_REQUEST);
        }
        boolean extendsEnd = oldEnd != null && (newEnd == null || newEnd.isAfter(oldEnd));
        if (extendsEnd) {
            throw new BusinessException(
                    "Kéo dài kỳ làm việc phải lập đơn gia hạn có xác nhận của thành viên, "
                            + "không sửa trực tiếp ngày kết thúc.",
                    HttpStatus.CONFLICT, "WORKING_EXTENSION_REQUIRES_RENEWAL");
        }
        if ("PENDING".equals(storedStatus) || today.isBefore(oldStart)) {
            if (newStart.isBefore(today)) {
                throw new BusinessException("WORKING_DATES_INVALID", HttpStatus.BAD_REQUEST);
            }
            return today.isBefore(newStart) ? "PENDING" : "WORKING";
        }
        if (!newStart.equals(oldStart)) {
            throw new BusinessException(
                    "Kỳ đang làm việc không đổi được ngày bắt đầu; chỉ rút ngắn ngày kết thúc.",
                    HttpStatus.CONFLICT, "WORKING_START_IMMUTABLE");
        }
        if (newEnd != null && !newEnd.isAfter(today)) {
            throw new BusinessException(
                    "Ngày kết thúc mới phải sau hôm nay; muốn dừng ngay hãy chấm dứt kỳ làm việc.",
                    HttpStatus.BAD_REQUEST, "WORKING_DATES_INVALID");
        }
        return "WORKING";
    }
}
