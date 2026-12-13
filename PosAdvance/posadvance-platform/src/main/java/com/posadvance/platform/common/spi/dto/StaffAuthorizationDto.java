package com.posadvance.platform.common.spi.dto;

import java.util.*;

public record StaffAuthorizationDto(String membershipId, String merchantId, String status, Long version,
        List<AssignableRoleDto> roles, Set<String> effectivePermissions, List<String> storeIds) {
}
