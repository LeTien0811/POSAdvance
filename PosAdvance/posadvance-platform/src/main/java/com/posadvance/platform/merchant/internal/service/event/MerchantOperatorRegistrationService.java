package com.posadvance.platform.merchant.internal.service.event;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.internal.dto.SetupWizardRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class MerchantOperatorRegistrationService {
    private final MerchantWriteApi merchantService;
    private final MemberWriteApi membershipCommand;
    private final MemberWorkingBootstrapApi workingBootstrap;
    private final StoreWriteApi storeService;
    private final BusinessActivitiesService businessActivitiesService;
    private final NativeIdentityFenceApi identityFence;
    private final com.posadvance.platform.group.api.GroupWriteApi groups;
    private final com.posadvance.platform.group.api.GroupCapabilityApi capabilities;
    private final com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi groupBindings;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public record GroupSetupResult(String groupId, String merchantId, String storeId, String workingId) {}
    private record Receipt(String requestHash, GroupSetupResult result) {}

    @Transactional(rollbackFor = Exception.class)
    public GroupSetupResult registerGroupOwner(
            com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest request, java.util.UUID key) {
        var jwt = SecurityUtils.requireAuthenticatedJwt();
        SecurityUtils.requireVerifiedEmail();
        String subject = jwt.getSubject();
        if (jwt.getIssuer() == null || subject == null || subject.isBlank() || key == null) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }
        String issuer = jwt.getIssuer().toString();
        String requestHash = fingerprint(request);
        return identityFence.withinUsers(java.util.List.of(subject), () -> {
            var previous = jdbc.query("""
                    SELECT request_hash, group_id, merchant_id, store_id, working_id
                    FROM merchants_schema.group_setup_receipt
                    WHERE issuer = ? AND subject = ? AND request_key = ?
                    """, (row, index) -> new Receipt(row.getString(1), new GroupSetupResult(
                            row.getString(2), row.getString(3), row.getString(4), row.getString(5))), issuer, subject, key);
            if (!previous.isEmpty()) {
                var receipt = previous.getFirst();
                if (!requestHash.equals(receipt.requestHash())) {
                    throw new BusinessException("GROUP_SETUP_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                }
                return receipt.result();
            }

            String memberId = membershipCommand.resolveVerifiedOwnerIdentity(subject);
            var group = groups.createForSetup(memberId, request.groupName(), request.groupTimeZoneId());
            var organization = request.organization();
            var merchant = merchantService.createMerchant(organization.getMerchantProfile());
            String merchantId = merchant.merchantId();
            groupBindings.linkForSetup(merchantId, group.groupId(), memberId);
            String workingId = workingBootstrap.initializeGroupOwner(memberId, group.groupId()).workingId();
            var store = storeService.createInitialStore(organization.getStore(), merchantId, workingId);
            assignActivities(organization, merchantId, store.storeId());
            capabilities.configureForSetup(group.groupId(), memberId, merchantId, store.storeId(), request.selected());
            jdbc.update("""
                    INSERT INTO merchants_schema.group_setup_receipt
                        (issuer, subject, request_key, request_hash, group_id, merchant_id, store_id, working_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, issuer, subject, key, requestHash, group.groupId(), merchantId, store.storeId(), workingId);
            return new GroupSetupResult(group.groupId(), merchantId, store.storeId(), workingId);
        });
    }

    private String fingerprint(com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest request) {
        try {
            var content = java.util.List.of(request.groupName(), request.groupTimeZoneId(),
                    request.selected().stream().map(Enum::name).sorted().toList(), request.organization());
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsBytes(content)));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalStateException("GROUP_SETUP_FINGERPRINT_FAILED", ex);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void registerWizardOwner(SetupWizardRequest request) {
        String subject = SecurityUtils.getAuthenticationUserInfo().subject();

        if (subject == null || subject.isBlank()) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        identityFence.withinUsers(java.util.List.of(subject), () -> {

            String canonicalMembershipId = membershipCommand.resolveVerifiedOwnerIdentity(subject); // Khởi tạo membership

            registerOwner(request, canonicalMembershipId); // Tạo merchant mới
            return null;
        });
    }

    private void registerOwner(
            SetupWizardRequest request,
            String canonicalMembershipId) {

        MerchantSummaryDto savedMerchant = merchantService.createMerchant(request.getMerchantProfile());

        if (savedMerchant == null) {
            throw new BusinessException("Created Merchant unsuccessfully", HttpStatus.SERVICE_UNAVAILABLE);
        }

        String ownerWorkingId = workingBootstrap.initializeMerchantOwner(
                canonicalMembershipId, savedMerchant.merchantId()).workingId();

        StoreSummaryDto store = storeService.createInitialStore(
                request.getStore(),
                savedMerchant.merchantId(),
                ownerWorkingId);

        if (store == null) {
            throw new BusinessException("Created Store unsuccessfully", HttpStatus.SERVICE_UNAVAILABLE);
        }

        assignActivities(request, savedMerchant.merchantId(), store.storeId());
        // goi su kien gan role cho merchant owner ve identity de gan role nguoi dung o keycloak
        workingBootstrap.enqueueBootstrapIdentity(savedMerchant.merchantId(), ownerWorkingId);
    }
    private void assignActivities(SetupWizardRequest request, String merchantId, String storeId) {
        // gan hoat dong doanh nghiep
        boolean isActivityStoreSuccess = this.businessActivitiesService.matchStoreWithActivities(
                request.getStoreBusinessActivities(),
                storeId);

        if (!isActivityStoreSuccess) {
            throw new BusinessException("Thêm Ngành Hàng Cho Cửa Hàng Không Thành Công",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

        boolean isActivityMerchantSuccess = this.businessActivitiesService.matchMerchantWithActivities(
                request.getBusinessActivities(),
                merchantId);

        if (!isActivityMerchantSuccess) {
            throw new BusinessException("Thêm Ngành Hàng Cho Thương Gia Không Thành Công",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

    }
}
