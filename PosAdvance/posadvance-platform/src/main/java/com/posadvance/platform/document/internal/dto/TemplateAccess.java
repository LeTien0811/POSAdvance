package com.posadvance.platform.document.internal.dto;

import com.posadvance.platform.document.internal.enums.OwnerScope;

/**
 * Internal evidence supplied by the future authorization/Workflow entry point.
 * Never bind from a request.
 */
public record TemplateAccess(
                OwnerScope ownerScope,
                String ownerId,
                String merchantId,
                String storeId,
                String membershipId,
                String assignmentDomain,
                String assignmentId) {
}
