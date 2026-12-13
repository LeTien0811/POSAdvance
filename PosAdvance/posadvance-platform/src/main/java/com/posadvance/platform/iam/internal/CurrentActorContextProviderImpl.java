package com.posadvance.platform.iam.internal;

import com.posadvance.platform.common.context.ApprovedExecutionActorApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.membership.api.MemberContextApi;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
@RequiredArgsConstructor
public class CurrentActorContextProviderImpl implements CurrentActorContextProvider {
    public static final String CURRENT_ACTOR_ATTRIBUTE = "POSADVANCE_CURRENT_ACTOR_CONTEXT";
    private static final String VERIFIED_ACTOR_ATTRIBUTE = CurrentActorContextProviderImpl.class.getName() + ".verifiedActor";

    private record RequestActor(Authentication authentication, CurrentActorContext actor) {
    }

    private final MemberContextApi memberContext;
    private final ObjectProvider<ApprovedExecutionActorApi> executionActors;
    private final ObjectProvider<com.posadvance.platform.admin.api.SystemMembershipQueryApi> systemMemberships;

    @Override
    public CurrentActorContext current() {
        ApprovedExecutionActorApi execution = executionActors.getIfAvailable();

        Optional<CurrentActorContext> approved = execution == null
                ? Optional.empty() : execution.currentApprovedActor();

        if (approved.isPresent()) {
            // Workflow cần xác minh lại actor không có JWT của người dùng trong request hiện tại.
            CurrentActorContext workflowActor = memberContext.resolveWorkflowMember(approved.get());
            publishVerifiedMembershipType(workflowActor);
            return workflowActor;
        }

        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        // Không tin giá trị client tự đặt: xóa trước, chỉ công bố lại sau xác minh.
        clearPublishedMembershipType(attributes);
        SecurityUtils.requireVerifiedEmail();
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        if (attributes instanceof ServletRequestAttributes) {
            Object cached = attributes.getAttribute(VERIFIED_ACTOR_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            if (cached instanceof RequestActor saved) {
                CurrentActorContext actor = saved.actor();
                if (saved.authentication() != SecurityContextHolder.getContext().getAuthentication()
                        || !jwt.getSubject().equals(actor.subject()) || !jwt.getIssuer().toString().equals(actor.issuer())) {
                    clearPublishedMembershipType(attributes);
                    throw denied();
                }
                publishVerifiedMembershipType(actor);
                return actor;
            }
        }
        String domainHeader = header(attributes, "X-Membership-Domain");
        String membershipId = header(attributes, "X-Membership-Id");
        String merchantId = header(attributes, "X-Merchant-Id");
        String storeId = header(attributes, "X-Store-Id");

        MembershipDomain domain = MembershipDomain.MERCHANT;
        if (domainHeader != null) {
            try {
                domain = MembershipDomain.valueOf(domainHeader);
            } catch (IllegalArgumentException ex) {
                throw denied();
            }
        }

        CurrentActorContext actor;
        if (domain == MembershipDomain.SYSTEM) {
            actor = resolveSystemActor(jwt, membershipId, merchantId, storeId);
        } else if (merchantId == null) {
            if (storeId != null || domain == MembershipDomain.STORE) {
                throw denied();
            }
            actor = domain == MembershipDomain.GROUP
                    ? memberContext.initMemberContext(MembershipDomain.GROUP, null, null)
                    : memberContext.initMemberContext();
            if (domain == MembershipDomain.GROUP && actor.membershipDomain() != MembershipDomain.GROUP) throw denied();
        } else {
            actor = memberContext.initMemberContext(domain, merchantId, storeId);
        }

        if (membershipId != null && !membershipId.equals(actor.membershipId())) {
            throw denied();
        }
        if (attributes instanceof ServletRequestAttributes) {
            attributes.setAttribute(VERIFIED_ACTOR_ATTRIBUTE,
                    new RequestActor(SecurityContextHolder.getContext().getAuthentication(), actor),
                    RequestAttributes.SCOPE_REQUEST);
        }
        publishVerifiedMembershipType(actor);
        return actor;
    }

    /**
     * Phân giải actor hệ thống canonical: SystemMembership ACTIVE thuộc đúng
     * subject JWT và JWT mang đúng Keycloak Role "System". Không tạo
     * Group/Merchant/Store giả; membership đã thu hồi khiến token cũ bị từ
     * chối ngay ở lần phân giải này.
     */
    private CurrentActorContext resolveSystemActor(
            org.springframework.security.oauth2.jwt.Jwt jwt,
            String selectedMembershipId, String merchantId, String storeId) {
        if (merchantId != null || storeId != null
                || !SecurityUtils.hasExactKeycloakRole(jwt, SecurityUtils.SYSTEM_KEYCLOAK_ROLE)) {
            throw denied();
        }
        var query = systemMemberships.getIfAvailable();
        if (query == null) {
            throw denied();
        }
        var membership = selectedMembershipId != null
                ? query.activeByMembershipId(parseMembershipId(selectedMembershipId))
                : query.activeByKeycloakUserId(jwt.getSubject());
        var view = membership.filter(m -> jwt.getSubject().equals(m.keycloakUserId())
                && "ACTIVE".equals(m.status())).orElseThrow(CurrentActorContextProviderImpl::denied);
        return new CurrentActorContext("SYSTEM", jwt.getSubject(), view.id().toString(), null,
                view.membershipType(), MembershipDomain.SYSTEM, null, null, null, view.revision(),
                null, null, jwt.getIssuer().toString(), "ACTIVE", null, null, null, null, null);
    }

    private static java.util.UUID parseMembershipId(String value) {
        try {
            return java.util.UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw denied();
        }
    }

    @Override
    public CurrentActorContext refresh() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes) {
            attributes.removeAttribute(VERIFIED_ACTOR_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            clearPublishedMembershipType(attributes);
        }
        return current();
    }

    /**
     * Công bố loại membership đã xác minh lên request attribute để các thành
     * phần đọc phụ trợ (SecurityUtils) dùng chung một nguồn sự thật.
     *
     * <p>Chỉ gọi sau khi actor đã được xác minh qua JWT và WorkingContext/
     * ownership, hoặc sau khi Workflow actor được xác minh lại từ bằng chứng
     * đã lưu. Giá trị client tự đặt trên request không bao giờ được tin: hàm
     * này luôn ghi đè bằng membershipType của actor đã xác minh. Ngoài phạm
     * vi request HTTP thì không có nơi để công bố và bỏ qua an toàn.
     */
    private void publishVerifiedMembershipType(CurrentActorContext actor) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (actor != null && attributes instanceof ServletRequestAttributes servlet) {
            servlet.getRequest().setAttribute(
                    SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE, actor.membershipType());
        }
    }

    /** Xóa loại membership đã công bố khi context bị vô hiệu hoặc đổi danh tính. */
    private void clearPublishedMembershipType(RequestAttributes attributes) {
        if (attributes instanceof ServletRequestAttributes servlet) {
            servlet.getRequest().removeAttribute(SecurityUtils.ATTR_CURRENT_MEMBERSHIP_TYPE);
        }
    }

    private String header(RequestAttributes attributes, String name) {
        if (!(attributes instanceof ServletRequestAttributes servlet)) {
            return null;
        }
        String value = servlet.getRequest().getHeader(name);
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static BusinessException denied() {
        return new BusinessException("AUTHORITATIVE_ACTOR_REQUIRED", HttpStatus.FORBIDDEN);
    }
}
