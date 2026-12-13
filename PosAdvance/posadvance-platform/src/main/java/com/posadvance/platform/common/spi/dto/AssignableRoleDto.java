package com.posadvance.platform.common.spi.dto;
import java.util.List;
public record AssignableRoleDto(String roleId,String code,String name,String roleScope,Long version,List<PermissionSummaryDto> permissions) {}
