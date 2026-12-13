package com.posadvance.platform.group.api;

public record GroupSummary(String groupId, String name, String timeZoneId, String status, Long version) {
}
