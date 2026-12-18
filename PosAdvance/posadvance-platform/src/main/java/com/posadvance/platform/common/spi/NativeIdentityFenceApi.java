package com.posadvance.platform.common.spi;

import java.util.List;
import java.util.function.Supplier;

/**
 * Là một giao kèo để các module chạy một đoạn nghiệp vụ dưới khóa theo tài
 * khoản Keycloak, Khi hàm này đang hoạt động dưới khóa của một keycloak User cụ
 * thể thì sẽ không có luồng khác truy cập vào keycloak user đó cho đến khi các
 * hàm bên trong body chạy xong và trả khóa
 */
public interface NativeIdentityFenceApi {
    <T> T withinUsers(List<String> keycloakUserIds, Supplier<T> body);

    /** Chỉ cho phép cập nhật desired state khi transaction đã giữ khóa identity. */
    void requireHeld(String keycloakUserId);
}
