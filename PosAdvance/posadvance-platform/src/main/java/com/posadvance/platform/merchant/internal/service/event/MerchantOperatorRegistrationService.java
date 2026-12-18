package com.posadvance.platform.merchant.internal.service.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.internal.dto.GroupOrganizationSetupRequest;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.dto.SetupWizardRequest;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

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

    public record GroupSetupResult(String groupId, String merchantId, String storeId, String workingId) {
    }

    private record Receipt(String requestHash, GroupSetupResult result) {
    }

    // Tạo chuỗi so khớp từ thông tin setup group người dùng gửi lên đảm bảo khớp
    // mới thực hiện
    private String fingerprint(GroupSetupWizardRequest request) {
        try {
            var content = List.of(request.groupName(), request.groupTimeZoneId(),
                    request.selected().stream().map(capability -> capability.name()).sorted().toList(),
                    request.organization());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsBytes(content)));
        } catch (NoSuchAlgorithmException | JsonProcessingException ex) {
            throw new IllegalStateException("GROUP_SETUP_FINGERPRINT_FAILED", ex);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public GroupSetupResult registerGroupOwner(
            GroupSetupWizardRequest request,
            UUID key) {

        var jwt = SecurityUtils.requireAuthenticatedJwt();
        SecurityUtils.requireVerifiedEmail();
        String subject = jwt.getSubject();

        if (jwt.getIssuer() == null || subject == null || subject.isBlank() || key == null) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        String issuer = jwt.getIssuer().toString();
        String requestHash = fingerprint(request);
        // đăng ký một luồng hoạt động duy nhất gáng vào subject id của user trên
        // keycloak
        return identityFence.withinUsers(List.of(subject), () -> {
            var previous = jdbc.query("""
                    SELECT request_hash, group_id, merchant_id, store_id, working_id
                    FROM merchants_schema.group_setup_receipt
                    WHERE issuer = ? AND subject = ? AND request_key = ?
                    """, (row, index) -> new Receipt(
                    row.getString(1),
                    new GroupSetupResult(
                            row.getString(2),
                            row.getString(3),
                            row.getString(4),
                            row.getString(5))),
                    issuer,
                    subject,
                    key);

            if (!previous.isEmpty()) {
                var receipt = previous.getFirst();
                if (!requestHash.equals(receipt.requestHash())) {
                    throw new BusinessException("GROUP_SETUP_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
                }
                return receipt.result();
            }

            // insert member mới nếu member chưa tồn tại
            String memberId = membershipCommand.resolveVerifiedOwnerIdentity(subject);

            // tạo group mới
            var group = groups.createForSetup(memberId, request.groupName(), request.groupTimeZoneId());

            var organization = request.organization();

            var merchant = merchantService.createMerchant(organization.getMerchantProfile());
            String merchantId = merchant.merchantId();

            groupBindings.linkForSetup(merchantId, group.groupId(), memberId);
            String workingId = workingBootstrap.initializeGroupOwner(memberId, group.groupId()).workingId();

            var store = storeService.createInitialStore(
                    resolveInitialStoreRequest(organization, request.groupTimeZoneId()),
                    merchantId,
                    workingId);

            assignActivities(organization, merchantId, store.storeId());

            capabilities.configureForSetup(group.groupId(), memberId, merchantId, store.storeId(), request.selected());

            jdbc.update("""
                    INSERT INTO merchants_schema.group_setup_receipt
                        (issuer, subject, request_key, request_hash, group_id, merchant_id, store_id, working_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, issuer, subject, key, requestHash, group.groupId(), merchantId, store.storeId(), workingId);
            // Intent cùng transaction với receipt; worker phải đối chiếu lại trạng thái
            // Core trước khi cấp IAM Role.
            jdbc.update("""
                    INSERT INTO merchants_schema.group_setup_iam_projection_intent (issuer, subject, request_key)
                    VALUES (?, ?, ?)
                    """, issuer, subject, key);

            return new GroupSetupResult(group.groupId(), merchantId, store.storeId(), workingId);
        });
    }

    @Transactional(rollbackFor = Exception.class)
    public void registerWizardOwner(SetupWizardRequest request) {
        String subject = SecurityUtils.getAuthenticationUserInfo().subject();

        if (subject == null || subject.isBlank()) {
            throw new BusinessException("OWNER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }

        identityFence.withinUsers(java.util.List.of(subject), () -> {

            String canonicalMembershipId = membershipCommand.resolveVerifiedOwnerIdentity(subject); // Khởi tạo
                                                                                                    // membership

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
        // goi su kien gan role cho merchant owner ve identity de gan role nguoi dung o
        // keycloak
        workingBootstrap.enqueueBootstrapIdentity(savedMerchant.merchantId(), ownerWorkingId);
    }

    /**
     * Chuyển đổi payload tổ chức tối giản sang hành vi gán ngành nghề dùng chung
     * của Core.
     */
    private void assignActivities(
            GroupOrganizationSetupRequest organization,
            String merchantId,
            String storeId) {

        SetupWizardRequest legacyView = new SetupWizardRequest();
        if (organization != null) {
            legacyView.setMerchantProfile(organization.getMerchantProfile());
            legacyView.setBusinessActivities(organization.getBusinessActivities());

            var effectiveStoreActivities = (organization.getStoreBusinessActivities() != null
                    && !organization.getStoreBusinessActivities().isEmpty())
                            ? organization.getStoreBusinessActivities()
                            : organization.getBusinessActivities();

            legacyView.setStoreBusinessActivities(effectiveStoreActivities);
            legacyView.setBankAccountProfileRequest(organization.getBankAccountProfileRequest());
        }
        assignActivities(legacyView, merchantId, storeId);
    }

    /**
     * Tạo StoreCreateRequest đầu tiên từ hồ sơ Doanh nghiệp nếu người dùng bỏ qua
     * bước nhập Store riêng.
     */
    private StoreCreateRequest resolveInitialStoreRequest(
            GroupOrganizationSetupRequest organization,
            String groupTimeZoneId) {
        if (organization == null) {
            return null;
        }
        var opt = organization.getStore();
        var profile = organization.getMerchantProfile();
        if (opt == null && profile == null) {
            return null;
        }
        String fallbackName = profile != null
                ? firstNonBlank(profile.getDisplayName(), profile.getLegalName())
                : null;
        String rawPhone = opt != null && hasText(opt.getStorePhone())
                ? opt.getStorePhone().trim()
                : (profile != null && hasText(profile.getPhone()) ? profile.getPhone().trim() : null);
        String validPhone = (rawPhone != null && rawPhone.matches("^\\d{10}$")) ? rawPhone : null;
        return StoreCreateRequest.builder()
                .storeName(firstNonBlank(opt != null ? opt.getStoreName() : null, fallbackName))
                .storeCode(opt != null ? firstNonBlank(opt.getStoreCode()) : null)
                .storeAddress(firstNonBlank(
                        opt != null ? opt.getStoreAddress() : null,
                        profile != null ? profile.getLegalAddress() : null))
                .storePhone(validPhone)
                .storeType(firstNonBlank(opt != null ? opt.getStoreType() : null, "PHYSICAL_STORE"))
                .receiptHeader(opt != null ? opt.getReceiptHeader() : null)
                .receiptFooter(opt != null ? opt.getReceiptFooter() : null)
                .timeZoneId(firstNonBlank(
                        opt != null ? opt.getTimeZoneId() : null,
                        profile != null ? profile.getTimeZoneId() : null,
                        groupTimeZoneId,
                        "Asia/Ho_Chi_Minh"))
                .inventoryTrackingMode(opt != null ? opt.getInventoryTrackingMode() : null)
                .build();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return null;
        }
        for (String candidate : candidates) {
            if (hasText(candidate)) {
                return candidate.trim();
            }
        }
        return null;
    }

    private void assignActivities(SetupWizardRequest request, String merchantId, String storeId) {
        // ARCH-01A FIX-02: Merchant activities first, Store subset validation
        // depends on the Merchant assignment already existing in this transaction.
        boolean isActivityMerchantSuccess = this.businessActivitiesService.matchMerchantWithActivities(
                request.getBusinessActivities(),
                merchantId);

        if (!isActivityMerchantSuccess) {
            throw new BusinessException("Thêm Ngành Hàng Cho Thương Gia Không Thành Công",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

        boolean isActivityStoreSuccess = this.businessActivitiesService.matchStoreWithActivities(
                request.getStoreBusinessActivities(),
                storeId);

        if (!isActivityStoreSuccess) {
            throw new BusinessException("Thêm Ngành Hàng Cho Cửa Hàng Không Thành Công",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }

    }
}
