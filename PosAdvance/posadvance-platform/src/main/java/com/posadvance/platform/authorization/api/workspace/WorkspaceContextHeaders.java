package com.posadvance.platform.authorization.api.workspace;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.util.Locale;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/**
 * WC-03 commit 2: lớp dùng chung đọc header ngữ cảnh theo tab
 * X-Context-Type / X-Context-Id. Helper thuần, không ThreadLocal nên
 * không rò ngữ cảnh tenant qua thread pool; caller giữ kết quả trong
 * phạm vi request. Thiếu cả hai header thì mặc định membershipScope
 * gốc (tương thích client cũ, kể cả reload từ modal xác thực lại).
 * Thiếu một nửa, type không hợp lệ, SYSTEM gửi ngữ cảnh customer
 * hoặc customer giả mạo SYSTEM đều 403 WORKSPACE_CONTEXT_INVALID.
 * Đích ngoài nhánh quyền, leo thang cấp cha, chéo nhánh, tổ chức
 * không ACTIVE đều 403 WORKSPACE_CONTEXT_REVOKED. Kế thừa cấp cha
 * theo DEC-QA-11: GROUP xuống Merchant/Store con, MERCHANT xuống
 * Store con. Lỗi đi qua GlobalExceptionHandler chuẩn: hợp đồng JSON là
 * HTTP 403, body ErrorResponse với field status chứa đúng mã
 * WORKSPACE_CONTEXT_INVALID hoặc WORKSPACE_CONTEXT_REVOKED (FE commit 3
 * đọc err.error.status), message là câu giải thích cho người dùng.
 */
public final class WorkspaceContextHeaders {

    public static final String TYPE_HEADER = "X-Context-Type";
    public static final String ID_HEADER = "X-Context-Id";
    public static final String INVALID = "WORKSPACE_CONTEXT_INVALID";
    public static final String REVOKED = "WORKSPACE_CONTEXT_REVOKED";

    /** Ngữ cảnh đã xác thực: cấp đích kèm mã tổ chức cha của đích. */
    public record ResolvedContext(String contextType, String groupId, String merchantId,
            String storeId, boolean headerPresent) {
    }

    private WorkspaceContextHeaders() {
    }

    /**
     * Chỉ kiểm tra định dạng header, không đối chiếu đích: dùng cho
     * workspace-targets để header của tab không cản hay lọc lệch
     * danh sách đích của bộ chuyển workspace.
     */
    public static void validateFormat(CurrentActorContext actor, String typeHeader, String idHeader) {
        parse(actor, typeHeader, idHeader);
    }

    /** Phân giải và đối chiếu đích với nhánh quyền của actor. */
    public static ResolvedContext resolve(CurrentActorContext actor, String typeHeader,
            String idHeader, OrganizationBranchApi branches) {
        var parsed = parse(actor, typeHeader, idHeader);
        if (parsed == null) {
            return defaultContext(actor);
        }
        String type = parsed[0];
        String id = parsed[1];
        if ("SYSTEM".equals(type)) {
            return new ResolvedContext("SYSTEM", null, null, null, true);
        }
        String scope = actor.membershipScope();
        return switch (type) {
            case "GROUP" -> {
                if (!"GROUP".equals(scope) || !Objects.equals(actor.groupId(), id)) {
                    throw revoked();
                }
                yield new ResolvedContext("GROUP", id, null, null, true);
            }
            case "MERCHANT" -> {
                var branch = branches.findActiveMerchantBranch(id).orElseThrow(WorkspaceContextHeaders::revoked);
                boolean allowed = ("GROUP".equals(scope) && Objects.equals(actor.groupId(), branch.groupId()))
                        || (("MERCHANT".equals(scope) || "BUSINESS".equals(scope))
                                && Objects.equals(actor.merchantId(), id));
                if (!allowed) {
                    throw revoked();
                }
                yield new ResolvedContext("MERCHANT", branch.groupId(), id, null, true);
            }
            case "STORE" -> {
                var branch = branches.findActiveStoreBranch(id).orElseThrow(WorkspaceContextHeaders::revoked);
                boolean allowed = ("GROUP".equals(scope) && Objects.equals(actor.groupId(), branch.groupId()))
                        || (("MERCHANT".equals(scope) || "BUSINESS".equals(scope))
                                && Objects.equals(actor.merchantId(), branch.merchantId()))
                        || ("STORE".equals(scope) && Objects.equals(actor.storeId(), id));
                if (!allowed) {
                    throw revoked();
                }
                yield new ResolvedContext("STORE", branch.groupId(), branch.merchantId(), id, true);
            }
            default -> throw invalid();
        };
    }

    /** Chuẩn hóa header; trả null khi thiếu cả hai (blank tính là thiếu). */
    private static String[] parse(CurrentActorContext actor, String typeHeader, String idHeader) {
        String type = typeHeader == null ? "" : typeHeader.trim().toUpperCase(Locale.ROOT);
        String id = idHeader == null ? "" : idHeader.trim();
        if (type.isEmpty() && id.isEmpty()) {
            return null;
        }
        if (type.isEmpty() || id.isEmpty() || actor == null) {
            throw invalid();
        }
        boolean systemActor = "SYSTEM".equals(actor.membershipScope());
        if (!java.util.Set.of("GROUP", "MERCHANT", "STORE", "SYSTEM").contains(type)
                || (systemActor && !"SYSTEM".equals(type))
                || (!systemActor && "SYSTEM".equals(type))) {
            throw invalid();
        }
        return new String[] { type, id };
    }

    private static ResolvedContext defaultContext(CurrentActorContext actor) {
        if (actor == null) {
            throw invalid();
        }
        String scope = actor.membershipScope() == null ? "" : actor.membershipScope();
        return switch (scope) {
            case "SYSTEM" -> new ResolvedContext("SYSTEM", null, null, null, false);
            case "GROUP" -> new ResolvedContext("GROUP", actor.groupId(), actor.merchantId(),
                    actor.storeId(), false);
            case "STORE" -> new ResolvedContext("STORE", actor.groupId(), actor.merchantId(),
                    actor.storeId(), false);
            default -> new ResolvedContext("MERCHANT", actor.groupId(), actor.merchantId(),
                    actor.storeId(), false);
        };
    }

    private static BusinessException invalid() {
        return new BusinessException("Ngữ cảnh workspace không hợp lệ, cần xác thực lại ngữ cảnh.",
                HttpStatus.FORBIDDEN, INVALID);
    }

    private static BusinessException revoked() {
        return new BusinessException("Ngữ cảnh workspace đã hết hiệu lực, cần xác thực lại ngữ cảnh.",
                HttpStatus.FORBIDDEN, REVOKED);
    }
}
