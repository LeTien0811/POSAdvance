package com.posadvance.platform.common.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Cấu hình hạ tầng lập lịch độc lập cho Core, tách khỏi MerchantOutboxPublisher
 * để NotificationWorker và các tác vụ @Scheduled vẫn hoạt động khi outbox.publisher.enabled=false.
 * Giữ một điểm bật @EnableScheduling duy nhất trong ứng dụng để tránh đăng ký trùng scheduler.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
