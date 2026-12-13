package com.example.IdentityProvisioningService.dto;

public record NativeStoreRoleAssignment(
        String eventId,
        String membershipDomain,
        String membershipId,
        String storeId,
        String keycloakUserId,
        long membershipVersion,
        String role) {
}
