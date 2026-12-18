package com.posadvance.platform.membership.internal.namechange;

/**
 * Cổng cập nhật tên trên Keycloak (nguồn sự thật của tên hiển thị).
 * Chỉ sửa firstName/lastName, giữ nguyên mọi trường khác của user.
 */
public interface KeycloakNameUpdatePort {

    void updateName(String subject, String firstName, String lastName);
}
