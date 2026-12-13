package com.posadvance.platform.merchant.api.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Kiểm tra shape contract DTO mà các module Finance, Inventory, Analytics
 * và Pricing đang đọc qua Merchant. Test chỉ khóa tên accessor và thứ tự
 * component; việc lọc tenant scope thuộc implementation của Merchant và
 * caller, không thuộc DTO.
 */
class MerchantQueryDtoContractTest {

    @Test
    void storeQueryDtoExposesIdentityOwnerNameAndStatus() {
        StoreQueryDto store = new StoreQueryDto("store-1", "merchant-1", "Cửa hàng 1", "ACTIVE");

        assertEquals("store-1", store.storeId());
        assertEquals("merchant-1", store.merchantId());
        assertEquals("Cửa hàng 1", store.storeName());
        assertEquals("ACTIVE", store.status());
    }

    @Test
    void membershipQueryDtoExposesIdentityTypeStatusAndVersion() {
        MembershipQueryDto membership = new MembershipQueryDto(
                "membership-1", "merchant-1", "subject-1", "MERCHANT_STAFF", "ACTIVE", 3L);

        assertEquals("membership-1", membership.membershipId());
        assertEquals("merchant-1", membership.merchantId());
        assertEquals("subject-1", membership.keycloakUserId());
        assertEquals("MERCHANT_STAFF", membership.membershipType());
        assertEquals("ACTIVE", membership.status());
        assertEquals(3L, membership.membershipVersion());
    }

    @Test
    void membershipVersionMayBeAbsent() {
        MembershipQueryDto membership = new MembershipQueryDto(
                "membership-1", "merchant-1", "subject-1", "MERCHANT_OWNER", "ACTIVE", null);

        assertNull(membership.membershipVersion());
    }
}
