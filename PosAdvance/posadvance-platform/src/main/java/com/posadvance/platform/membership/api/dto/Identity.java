package com.posadvance.platform.membership.api.dto;

public record Identity(
        String membershipId,
        String subject,
        String status,
        long version) {
}