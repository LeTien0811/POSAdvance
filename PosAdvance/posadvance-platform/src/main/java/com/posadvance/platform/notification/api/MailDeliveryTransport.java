package com.posadvance.platform.notification.api;

public interface MailDeliveryTransport {
    boolean configured();

    void send(String recipient, MailContracts.Rendered rendered);

    /** Recall chỉ được thử khi provider hỗ trợ thật; mặc định SMTP không hỗ trợ. */
    default boolean recallSupported() {
        return false;
    }

    /** Trả true chỉ khi provider xác nhận đã thu hồi; không suy diễn từ việc đã gọi API. */
    default boolean recall(String deliveryId) {
        return false;
    }
}
