package com.posadvance.platform.media.internal.config;

import java.time.Duration;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import lombok.Setter;

/**
 * Cấu hình app.media.* (Media Đợt 2). Credential bind từ biến môi
 * trường CLOUDINARY_* do Owner tự điền, không ghi secret thật vào
 * repo/log; toString không in credential.
 *
 * Fail-fast khi khởi động:
 * - provider=cloudinary mà thiếu credential: không khởi động (mọi profile).
 * - provider=noop ở profile vận hành (prod/production/qa/staging):
 *   không khởi động; noop chỉ cho test/local.
 * - upload-claim-stale-seconds không lớn hơn tổng timeout provider:
 *   không khởi động (ngưỡng thu hồi UPLOADING treo phải lớn hơn
 *   connect + read timeout cộng biên xử lý).
 * - provider lạ: không khởi động.
 */
@Component
@ConfigurationProperties(prefix = "app.media")
@Getter
@Setter
public class MediaProperties {

    public static final String PROVIDER_CLOUDINARY = "cloudinary";
    public static final String PROVIDER_NOOP = "noop";

    private static final Set<String> OPERATIONAL_PROFILES =
            Set.of("prod", "production", "qa", "staging");

    private String provider = PROVIDER_NOOP;
    private String cloudName = "";
    private String apiKey = "";
    private String apiSecret = "";
    private long maxFileBytes = 2L * 1024 * 1024;
    private int maxWidth = 4096;
    private int maxHeight = 4096;
    private long maxPixels = 16_777_216L;
    private int rateLimitPerMinute = 10;
    private int unattachedQuotaPerDay = 50;
    private long uploadClaimStaleSeconds = 60;
    private Duration connectTimeout = Duration.ofSeconds(5);
    private Duration readTimeout = Duration.ofSeconds(15);

    @Autowired(required = false)
    private transient Environment environment;

    @PostConstruct
    void validateOnStartup() {
        validate(environment == null ? new String[0] : environment.getActiveProfiles());
    }

    /** Tách khỏi Environment để unit test offline kiểm chứng fail-fast. */
    public void validate(String[] activeProfiles) {
        String normalized = provider == null ? "" : provider.trim().toLowerCase();
        if (!PROVIDER_CLOUDINARY.equals(normalized) && !PROVIDER_NOOP.equals(normalized)) {
            throw new IllegalStateException(
                    "app.media.provider không hợp lệ: chỉ nhận cloudinary hoặc noop");
        }
        provider = normalized;
        if (connectTimeout == null || readTimeout == null
                || connectTimeout.isNegative() || connectTimeout.isZero()
                || readTimeout.isNegative() || readTimeout.isZero()) {
            throw new IllegalStateException(
                    "app.media connect/read timeout phải lớn hơn 0");
        }
        long timeoutBudgetSeconds = connectTimeout.toSeconds() + readTimeout.toSeconds();
        if (uploadClaimStaleSeconds <= timeoutBudgetSeconds) {
            throw new IllegalStateException(
                    "app.media.upload-claim-stale-seconds phải lớn hơn tổng timeout "
                            + "provider (connect + read)");
        }
        if (maxFileBytes <= 0 || maxWidth <= 0 || maxHeight <= 0 || maxPixels <= 0
                || rateLimitPerMinute <= 0 || unattachedQuotaPerDay <= 0) {
            throw new IllegalStateException(
                    "app.media giới hạn file/pixel/quota/rate-limit phải lớn hơn 0");
        }
        if (PROVIDER_CLOUDINARY.equals(normalized)
                && (isBlank(cloudName) || isBlank(apiKey) || isBlank(apiSecret))) {
            throw new IllegalStateException(
                    "app.media.provider=cloudinary nhưng thiếu credential "
                            + "CLOUDINARY_CLOUD_NAME/CLOUDINARY_API_KEY/CLOUDINARY_API_SECRET");
        }
        if (PROVIDER_NOOP.equals(normalized) && activeProfiles != null) {
            for (String profile : activeProfiles) {
                if (profile != null
                        && OPERATIONAL_PROFILES.contains(profile.trim().toLowerCase())) {
                    throw new IllegalStateException(
                            "app.media.provider=noop không được phép ở profile vận hành "
                                    + profile.trim().toLowerCase());
                }
            }
        }
    }

    public boolean isCloudinary() {
        return PROVIDER_CLOUDINARY.equals(provider);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Override
    public String toString() {
        // Tuyệt đối không in cloudName/apiKey/apiSecret.
        return "MediaProperties[provider=" + provider
                + ", maxFileBytes=" + maxFileBytes
                + ", maxWidth=" + maxWidth + ", maxHeight=" + maxHeight
                + ", maxPixels=" + maxPixels
                + ", rateLimitPerMinute=" + rateLimitPerMinute
                + ", unattachedQuotaPerDay=" + unattachedQuotaPerDay
                + ", uploadClaimStaleSeconds=" + uploadClaimStaleSeconds
                + ", connectTimeout=" + connectTimeout
                + ", readTimeout=" + readTimeout + "]";
    }
}
