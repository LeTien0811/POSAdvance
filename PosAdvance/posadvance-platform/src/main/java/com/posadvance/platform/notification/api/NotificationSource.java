package com.posadvance.platform.notification.api;

import java.util.Map;
import com.posadvance.platform.notification.api.NotificationApi.*;

/**
 * Source owns eligibility, authoritative recipient, safe variables and
 * server-generated action URL.
 */
public interface NotificationSource {
    SourceKind kind();

    record Content(String email, Map<String, String> variables, String actionUrl) {
        @Override
        public String toString() {
            return "NotificationContent[redacted]";
        }
    }

    Content resolve(SendMailCommand command);

    /**
     * Lệnh thư đính chính idempotent khi thư gốc đã gửi và không recall được.
     * Nguồn không có correction thì trả empty; không bịa nội dung thay nguồn.
     */
    default java.util.Optional<SendMailCommand> correctionCommand(SendMailCommand original) {
        return java.util.Optional.empty();
    }
}
