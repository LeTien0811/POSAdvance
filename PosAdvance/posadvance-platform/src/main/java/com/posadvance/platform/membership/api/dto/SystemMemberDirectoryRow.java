package com.posadvance.platform.membership.api.dto;

/** Một dòng thư mục member cấp hệ thống do membership module sở hữu. */
public record SystemMemberDirectoryRow(String memberId, String displayName, String email,
        String level, String workingSpaceId, String roleId, String status) {
}
