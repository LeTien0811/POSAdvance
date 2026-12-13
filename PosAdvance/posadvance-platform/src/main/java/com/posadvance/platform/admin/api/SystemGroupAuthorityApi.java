package com.posadvance.platform.admin.api;

import java.util.UUID;

public interface SystemGroupAuthorityApi {
    String STATUS = "GROUP_STATUS_MANAGE";
    String SALES_READ = "GROUP_SALES_VIEW";
    String requireGroupAuthority(UUID membershipId, String permission, String groupId);
}
