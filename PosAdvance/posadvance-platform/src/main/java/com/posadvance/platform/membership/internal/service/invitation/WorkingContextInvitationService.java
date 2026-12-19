package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.authorization.api.role.BusinessRoleQueryApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceContextHeaders;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStaffInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.CreateWorkingContextInvitationRequest;
import com.posadvance.platform.membership.internal.dto.invitation.WorkingContextInvitationResponse;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.store.api.StoreQueryApi;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Facade mời thành viên theo WorkingContext. Giữ nguyên ba engine mời hiện
 * có (GroupInvitation, StaffInvitation, StoreInvitation native) và chỉ
 * chuẩn hóa đầu vào: context đã xác thực từ header X-Context-Type/Id cộng
 * đích targetScope/targetId, kiểm tra ma trận nhánh rồi định tuyến
 * GROUP, MERCHANT, STORE về đúng engine. Đích Store luôn đi đường Store
 * native. Không tin selector tổ chức từ client: mọi ID đều đối chiếu lại
 * với nhánh của actor và context.
 */
@Service
@RequiredArgsConstructor
public class WorkingContextInvitationService {
    private final CurrentActorContextProvider actors;
    private final OrganizationBranchApi branches;
    private final ScopedPermissionApi permissions;
    private final BusinessRoleQueryApi roles;
    private final GroupQueryApi groups;
    private final MerchantQueryApi merchants;
    private final StoreQueryApi stores;
    private final InvitationIssueService issue;
    private final GroupInvitationService groupInvitations;

    public record Candidates(String targetScope, String targetId, String timeZoneId,
            List<BusinessRoleQueryApi.InvitationCandidate> roles) {
    }

    /**
     * Ma trận mời theo context: GROUP mời Group/Merchant/Store trong nhánh,
     * MERCHANT mời Merchant/Store thuộc Merchant, STORE chỉ chính Store
     * đang chọn.
     */
    static boolean matrixAllows(WorkspaceContextHeaders.ResolvedContext context, String targetScope,
            OrganizationBranchApi.Branch targetBranch) {
        if (context == null || targetScope == null || targetBranch == null) return false;
        return switch (context.contextType()) {
            case "GROUP" -> context.groupId() != null && context.groupId().equals(targetBranch.groupId());
            case "MERCHANT" -> !"GROUP".equals(targetScope) && context.merchantId() != null
                    && context.merchantId().equals(targetBranch.merchantId());
            case "STORE" -> "STORE".equals(targetScope) && context.storeId() != null
                    && context.storeId().equals(targetBranch.storeId());
            default -> false;
        };
    }

    private BusinessException targetNotFound() {
        // Đích ngoài nhánh và đích không tồn tại dùng chung một lỗi để không
        // lộ sự tồn tại của tổ chức ngoài phạm vi.
        return new BusinessException("Không tìm thấy tổ chức đích trong phạm vi làm việc hiện tại.",
                HttpStatus.NOT_FOUND, "INVITATION_TARGET_NOT_FOUND");
    }

    private OrganizationBranchApi.Branch targetBranch(String targetScope, String targetId) {
        if (targetId == null || targetId.isBlank()) throw targetNotFound();
        return switch (targetScope == null ? "" : targetScope) {
            case "GROUP" -> groups.findById(targetId).filter(group -> "ACTIVE".equals(group.status()))
                    .map(group -> new OrganizationBranchApi.Branch(targetId, null, null))
                    .orElseThrow(this::targetNotFound);
            case "MERCHANT" -> branches.findActiveMerchantBranch(targetId).orElseThrow(this::targetNotFound);
            case "STORE" -> branches.findActiveStoreBranch(targetId).orElseThrow(this::targetNotFound);
            default -> throw new BusinessException("Cấp tổ chức đích không hợp lệ.",
                    HttpStatus.BAD_REQUEST, "INVITATION_TARGET_SCOPE_INVALID");
        };
    }

    private record Resolved(CurrentActorContext actor, WorkspaceContextHeaders.ResolvedContext context,
            OrganizationBranchApi.Branch branch) {
    }

    private Resolved resolve(String contextType, String contextId, String targetScope, String targetId) {
        CurrentActorContext actor = actors.current();
        var context = WorkspaceContextHeaders.resolve(actor, contextType, contextId, branches);
        var branch = targetBranch(targetScope, targetId);
        if (!matrixAllows(context, targetScope, branch)) throw targetNotFound();
        if (!permissions.allowed(actor, "MEMBERSHIP_INVITATION")
                || !permissions.allowed(actor, "ROLE_ASSIGN")) {
            throw new BusinessException("Bạn không có quyền mời thành viên và gán role tại phạm vi này.",
                    HttpStatus.FORBIDDEN, "INVITATION_SCOPE_DENIED");
        }
        return new Resolved(actor, context, branch);
    }

    @Transactional(readOnly = true)
    public Candidates candidates(String contextType, String contextId, String targetScope, String targetId) {
        Resolved resolved = resolve(contextType, contextId, targetScope, targetId);
        String timeZoneId = switch (targetScope) {
            case "GROUP" -> groups.findById(targetId).orElseThrow(this::targetNotFound).timeZoneId();
            case "MERCHANT" -> merchants.findMerchantTimeZone(targetId).orElseThrow(this::targetNotFound);
            default -> stores.findStoreTimeZone(targetId).orElseThrow(this::targetNotFound);
        };
        return new Candidates(targetScope, targetId, timeZoneId,
                roles.invitationCandidates(resolved.actor(), targetScope, targetId));
    }

    public WorkingContextInvitationResponse create(String contextType, String contextId,
            CreateWorkingContextInvitationRequest request) {
        Resolved resolved = resolve(contextType, contextId, request.targetScope(), request.targetId());
        Set<String> roleIds = request.resolvedRoleIds();
        if (roleIds.size() != 1) {
            throw new BusinessException("Mỗi lời mời chỉ gán đúng một role.",
                    HttpStatus.BAD_REQUEST, "INVITATION_ROLE_REQUIRED");
        }
        String roleId = roleIds.iterator().next();
        // Kiểm tra role theo đúng đích trước khi vào engine để lỗi 404/403
        // Phương án A nhất quán ở mọi đường mời.
        roles.inspectInvitationRole(resolved.actor(), roleId, request.targetScope(), request.targetId());
        return switch (request.targetScope()) {
            case "GROUP" -> createGroup(request, roleId);
            case "MERCHANT" -> createMerchant(resolved, request, roleId);
            default -> createStore(resolved, request, roleId);
        };
    }

    private WorkingContextInvitationResponse createGroup(CreateWorkingContextInvitationRequest request,
            String roleId) {
        var draft = groupInvitations.draft(request.targetId(), null, null,
                new GroupInvitationService.Draft(request.email(),
                        (request.firstName().trim() + " " + request.lastName().trim()).trim(), roleId,
                        request.workingStart(), request.workingEnd(), request.timeZoneId(), request.phone()));
        var view = groupInvitations.send(draft.invitationId(), draft.version());
        return new WorkingContextInvitationResponse(view.invitationId(), "GROUP", view.groupId(), null,
                view.status(), view.expiresAt(), view.version(), view.roleId(), request.email(), view.phone(),
                view.start(), view.end(), view.timezone());
    }

    private void requireMerchantSelection(CurrentActorContext actor, String merchantId) {
        // Engine Merchant/Store neo theo Merchant đã chọn của actor; selector
        // này đã được provider xác minh thuộc nhánh, facade chỉ đối chiếu
        // khớp đích chứ không tin giá trị client tự khai.
        if (!merchantId.equals(actor.merchantId())) {
            throw new BusinessException(
                    "Hãy chuyển ngữ cảnh làm việc sang doanh nghiệp đích rồi mời lại.",
                    HttpStatus.CONFLICT, "INVITATION_CONTEXT_SELECTION_REQUIRED");
        }
    }

    private WorkingContextInvitationResponse createMerchant(Resolved resolved,
            CreateWorkingContextInvitationRequest request, String roleId) {
        requireMerchantSelection(resolved.actor(), request.targetId());
        var response = issue.createStaff(new CreateStaffInvitationRequest(request.firstName(), request.lastName(),
                request.email(), request.phone(), Set.of(roleId), "MERCHANT", Set.of(),
                request.workingStart(), request.workingEnd(), request.timeZoneId(), null, null, roleId));
        return new WorkingContextInvitationResponse(response.invitationId(), "MERCHANT", response.merchantId(),
                response.merchantId(), response.status(), response.expiresAt(), response.version(), roleId,
                response.email(), response.phone(), response.workingStart(), response.workingEnd(),
                response.timeZoneId());
    }

    private WorkingContextInvitationResponse createStore(Resolved resolved,
            CreateWorkingContextInvitationRequest request, String roleId) {
        requireMerchantSelection(resolved.actor(), resolved.branch().merchantId());
        var response = issue.createStore(request.targetId(), new CreateStoreInvitationRequest(request.firstName(),
                request.lastName(), request.email(), Set.of(roleId), request.workingStart(), request.workingEnd(),
                request.timeZoneId(), null, null, roleId, request.phone()));
        return new WorkingContextInvitationResponse(response.id(), "STORE", response.storeId(),
                response.merchantId(), response.status(), response.expiresAt(), response.version(), roleId,
                request.email(), response.phone(), response.workingStart(), response.workingEnd(),
                response.timeZoneId());
    }
}
