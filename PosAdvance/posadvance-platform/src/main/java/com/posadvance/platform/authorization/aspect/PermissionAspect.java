package com.posadvance.platform.authorization.aspect;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.permission.PermissionQueryApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.RequirePermission;
import com.posadvance.platform.common.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Objects;

/**
 * AOP Aspect chặn các method có đánh dấu {@link RequirePermission}.
 * Chịu trách nhiệm:
 * 1. Thu thập ngữ cảnh Principal (MerchantId, StoreId, JWT) và Resource (Type,
 * Id).
 * 2. Gọi AuthorizationApi nội bộ của Monolith để đánh giá quyền tập trung.
 * 3. Chặn đứng request và trả HTTP 403 Forbidden nếu không có quyền.
 */
@Aspect
@Component
@Slf4j
@RequiredArgsConstructor
public class PermissionAspect {

    private final AuthorizationApi authorizationApi;
    private final CurrentActorContextProvider actors;
    private final PermissionQueryApi permissionQuery;

    // tao annotation de check Permission
    @Around("@annotation(requirePermission)")
    public Object enforcePermission(ProceedingJoinPoint joinPoint, RequirePermission requirePermission)
            throws Throwable {

        String action = requirePermission.action();
        String resourceType = requirePermission.resourceType();

        CurrentActorContext actor = actors.current();
        String merchantId = actor.merchantId();

        String storeId = actor.storeId();

        String resourceId = null;

        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        String[] paramNames = signature.getParameterNames();
        Object[] args = joinPoint.getArgs();

        if (paramNames != null && args != null) {
            for (int i = 0; i < paramNames.length; i++) {
                String paramName = paramNames[i];
                Object arg = args[i];
                if (arg == null) {
                    continue;
                }

                // Tìm resourceId
                if (!requirePermission.resourceIdParam().isEmpty()
                        && paramName.equals(requirePermission.resourceIdParam())) {
                    resourceId = String.valueOf(arg);
                } else if (resourceId == null && ("id".equalsIgnoreCase(paramName)
                        || "categoryId".equalsIgnoreCase(paramName) || "productId".equalsIgnoreCase(paramName))) {
                    resourceId = String.valueOf(arg);
                }

                // Tìm storeId nếu SecurityContext chưa có
                // An explicitly declared target is the resource being mutated; a JWT/context
                // Store
                // must not redirect authorization to another assigned Store.
                if (!requirePermission.storeIdParam().isEmpty() && paramName.equals(requirePermission.storeIdParam())) {
                    storeId = String.valueOf(arg);
                } else if (storeId == null || storeId.isBlank()) {
                    if (!requirePermission.storeIdParam().isEmpty()
                            && paramName.equals(requirePermission.storeIdParam())) {
                        storeId = String.valueOf(arg);
                    } else if ("storeId".equalsIgnoreCase(paramName)) {
                        storeId = String.valueOf(arg);
                    } else {
                        // Thử lấy storeId từ DTO nếu có getter getStoreId()
                        try {
                            Method getStoreIdMethod = arg.getClass().getMethod("getStoreId");
                            Object val = getStoreIdMethod.invoke(arg);
                            if (val instanceof String s && !s.isBlank()) {
                                storeId = s;
                            }
                        } catch (NoSuchMethodException ignored) {
                        } catch (Exception ex) {
                            log.debug("Không thể đọc getStoreId() từ arg: {}", ex.getMessage());
                        }
                    }
                }
            }
        }

        log.debug("Thẩm quyền action [{}] trên Resource [{}], id [{}], merchant [{}], store [{}]",
                action, resourceType, resourceId, merchantId, storeId);

        String[] actions = action.contains(",") ? action.split("\\s*,\\s*") : new String[] { action };

        // Actor hệ thống không có Merchant/Store context: quyền được quyết
        // định bởi permission scope SYSTEM đã cấp qua System Role (đã xác
        // minh SystemMembership ACTIVE + Keycloak Role "System" khi phân
        // giải actor), không qua AuthorizationApi nghiệp vụ.
        if ("SYSTEM".equals(actor.membershipScope())) {
            var granted = permissionQuery.findOwnActivePermissions(actor).stream()
                    .map(com.posadvance.platform.authorization.api.dto.permission.PermissionsResponse::getCode)
                    .collect(java.util.stream.Collectors.toSet());
            for (String singleAction : actions) {
                if (granted.contains(singleAction)) {
                    return joinPoint.proceed();
                }
            }
            throw new BusinessException(
                    "Bạn không có quyền thực hiện hành động này (" + action + "). Quyết định: DENY [PERMISSION_DENIED]",
                    HttpStatus.FORBIDDEN);
        }

        AuthorizationDecisionDto response = null;

        for (String singleAction : actions) {
            response = authorizationApi.author(
                    singleAction,
                    resourceType,
                    resourceId,
                    storeId,
                    SecurityUtils.requireAuthenticatedJwt().getSubject());
            if (response != null && response.isAllowed()) {
                break;
            }
        }

        // 4. Đánh giá quyết định ALLOW hay DENY
        if (response == null || !response.isAllowed()
                || (actor.merchantId() == null && !("GROUP".equals(actor.membershipScope()) && actor.groupId() != null))
                || actor.membershipId() == null
                || !Objects.equals(actor.merchantId(), response.merchantId())
                || !Objects.equals(actor.membershipId(), response.membershipId())) {
            String reason = response != null ? response.reason() : "DENIED";
            log.warn("Truy cập bị TỪ CHỐI cho actions [{}] trên [{}] (id: {}). Lý do: {}",
                    action, resourceType, resourceId, reason);
            if ("OPERATIONAL_SHIFT_REQUIRED".equals(reason)) {
                throw new BusinessException(reason, HttpStatus.FORBIDDEN);
            }
            throw new BusinessException(
                    "Bạn không có quyền thực hiện hành động này (" + action + "). Quyết định: DENY"
                            + (reason != null ? " [" + reason + "]" : ""),
                    HttpStatus.FORBIDDEN);
        }

        return joinPoint.proceed();
    }
}
