package com.posadvance.platform.merchant.internal.service.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.api.dto.MerchantStatus;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.internal.dto.GroupOrganizationSetupRequest;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Kiểm chứng Simplified Setup Wizard:
 * - Bỏ qua bước nhập Store: tự tạo StoreCreateRequest đầu tiên kế thừa từ Merchant profile.
 * - Ngành nghề Store kế thừa từ businessActivities khi storeBusinessActivities bỏ trống.
 * - Idempotency key kiểm tra xung đột chính xác khi đổi payload.
 */
class SimplifiedGroupSetupTest {

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private static void authenticateVerifiedUser() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "none")
                .subject("sub-simplified")
                .issuer("https://auth.test/realms/BanHangSo")
                .claim("email_verified", true)
                .claim("email", "owner-qa@posadvance.local")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    @Test
    @SuppressWarnings("unchecked")
    void simplifiedPayloadWithoutStoreInheritsMerchantProfileAndActivitiesAndChecksConflict() {
        authenticateVerifiedUser();

        var merchants = mock(MerchantWriteApi.class);
        var members = mock(MemberWriteApi.class);
        var workingBootstrap = mock(MemberWorkingBootstrapApi.class);
        var stores = mock(StoreWriteApi.class);
        var activities = mock(BusinessActivitiesService.class);
        var fence = mock(NativeIdentityFenceApi.class);
        var groups = mock(GroupWriteApi.class);
        var capabilities = mock(GroupCapabilityApi.class);
        var groupBindings = mock(MerchantGroupAssignmentApi.class);
        var jdbc = mock(JdbcTemplate.class);
        var mapper = new ObjectMapper();

        when(fence.withinUsers(any(), any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(1)).get());
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any())).thenReturn(List.of());
        when(members.resolveVerifiedOwnerIdentity("sub-simplified")).thenReturn("mem-1");
        when(groups.createForSetup("mem-1", "Hệ Thống Hòa Bình", "Asia/Ho_Chi_Minh"))
                .thenReturn(new GroupSummary("grp-1", "Hệ Thống Hòa Bình", "Asia/Ho_Chi_Minh", "ACTIVE", 1L));
        when(merchants.createMerchant(any()))
                .thenReturn(new MerchantSummaryDto("mrc-1", "Cửa Hàng Hòa Bình", null, MerchantStatus.ACTIVE));
        when(workingBootstrap.initializeGroupOwner("mem-1", "grp-1")).thenReturn(new WorkingContextView(
                "wrk-1", "mem-1", "grp-1", "GROUP", "GROUP_OWNER", "iam-rbac-04-group-owner",
                LocalDate.of(2026, 12, 14), null, "Asia/Ho_Chi_Minh", "WORKING", 1L));
        when(stores.createInitialStore(any(StoreCreateRequest.class), eq("mrc-1"), eq("wrk-1")))
                .thenReturn(new StoreSummaryDto("str-1", "Cửa Hàng Hòa Bình", "12 Nguyễn Huệ, Quận 1", "0912345678",
                        "PHYSICAL_STORE", StoreStatus.ACTIVE, null, null, "Asia/Ho_Chi_Minh", null, 1L, null, null, null, null));
        when(activities.matchStoreWithActivities(any(), eq("str-1"))).thenReturn(true);
        when(activities.matchMerchantWithActivities(any(), eq("mrc-1"))).thenReturn(true);

        var profile = CreateMerchantRequest.builder()
                .displayName("Cửa Hàng Hòa Bình")
                .legalName("Công Ty TNHH Hòa Bình")
                .legalAddress("12 Nguyễn Huệ, Quận 1")
                .representativeName("Nguyễn Văn A")
                .phone("0912345678")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();
        var acts = List.of(new ActivitiesRequest("RETAIL_SALES", true));
        var organization = GroupOrganizationSetupRequest.builder()
                .merchantProfile(profile)
                .store(null)
                .businessActivities(acts)
                .storeBusinessActivities(null)
                .build();
        var req = new GroupSetupWizardRequest("Hệ Thống Hòa Bình", "Asia/Ho_Chi_Minh",
                Set.of(Capability.SALES), organization);

        var service = new MerchantOperatorRegistrationService(
                merchants, members, workingBootstrap, stores, activities,
                fence, groups, capabilities, groupBindings, jdbc, mapper);

        var result = service.registerGroupOwner(req, UUID.randomUUID());
        assertEquals("grp-1", result.groupId());
        assertEquals("mrc-1", result.merchantId());
        assertEquals("str-1", result.storeId());
        assertEquals("wrk-1", result.workingId());

        var storeCaptor = org.mockito.ArgumentCaptor.forClass(StoreCreateRequest.class);
        verify(stores).createInitialStore(storeCaptor.capture(), eq("mrc-1"), eq("wrk-1"));
        StoreCreateRequest inherited = storeCaptor.getValue();
        assertEquals("Cửa Hàng Hòa Bình", inherited.getStoreName());
        assertEquals("12 Nguyễn Huệ, Quận 1", inherited.getStoreAddress());
        assertEquals("0912345678", inherited.getStorePhone());
        assertEquals("PHYSICAL_STORE", inherited.getStoreType());
        assertNull(inherited.getStoreCode());
        verify(activities).matchStoreWithActivities(acts, "str-1");
        verify(capabilities).configureForSetup("grp-1", "mem-1", "mrc-1", "str-1", Set.of(Capability.SALES));

        // Đổi payload với cùng key -> phải ném 409 CONFLICT nếu receipt cũ khác hash
        UUID conflictKey = UUID.randomUUID();
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), eq(conflictKey)))
                .thenReturn(List.of(new Object[] {})).thenAnswer(inv -> {
                    RowMapper<?> rm = inv.getArgument(1);
                    var rs = mock(java.sql.ResultSet.class);
                    when(rs.getString(1)).thenReturn("different-hash");
                    when(rs.getString(2)).thenReturn("grp-1");
                    when(rs.getString(3)).thenReturn("mrc-1");
                    when(rs.getString(4)).thenReturn("str-1");
                    when(rs.getString(5)).thenReturn("wrk-1");
                    return List.of(rm.mapRow(rs, 0));
                });
        // Gọi lại với receipt khác hash giả lập
        jdbc.query("sql", (rs, i) -> rs, "a", "b", conflictKey);
        BusinessException conflict = assertThrows(BusinessException.class, () -> service.registerGroupOwner(req, conflictKey));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
    }
}
