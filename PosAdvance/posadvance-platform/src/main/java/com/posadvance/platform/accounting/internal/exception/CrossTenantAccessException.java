package com.posadvance.platform.accounting.internal.exception;

public class CrossTenantAccessException extends RuntimeException {
    public CrossTenantAccessException(String message) {
        super(message);
    }

    public CrossTenantAccessException(String resourceType, String expectedMerchant, String actualMerchant) {
        super(String.format("CROSS_TENANT_VIOLATION: Attempted to access %s of tenant %s from context %s", 
                resourceType, actualMerchant, expectedMerchant));
    }
}
