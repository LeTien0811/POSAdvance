package com.posadvance.platform.media.internal.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;

import org.junit.jupiter.api.Test;

/**
 * Media Đợt 2 Commit 1a: fail-fast cấu hình app.media.*. Chưa chạy
 * phía Muse (NOT_RUN), Owner chạy mvn -Dtest=MediaPropertiesTest test.
 */
class MediaPropertiesTest {

    @Test
    void noopAllowedOutsideOperationalProfiles() {
        var props = new MediaProperties();
        assertDoesNotThrow(() -> props.validate(new String[] {}));
        assertDoesNotThrow(() -> props.validate(new String[] { "local", "test" }));
    }

    @Test
    void noopFailsFastOnOperationalProfile() {
        var props = new MediaProperties();
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] { "prod" }));
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] { "qa" }));
    }

    @Test
    void cloudinaryWithoutCredentialsFailsFastEverywhere() {
        var props = new MediaProperties();
        props.setProvider("cloudinary");
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] {}));
        props.setCloudName("demo");
        props.setApiKey("key");
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] { "local" }));
    }

    @Test
    void cloudinaryWithCredentialsPassesAndToStringHidesSecret() {
        var props = new MediaProperties();
        props.setProvider("cloudinary");
        props.setCloudName("demo");
        props.setApiKey("key-value");
        props.setApiSecret("secret-value");
        assertDoesNotThrow(() -> props.validate(new String[] { "prod" }));
        assertFalse(props.toString().contains("secret-value"));
        assertFalse(props.toString().contains("key-value"));
    }

    @Test
    void staleThresholdMustExceedProviderTimeoutBudget() {
        var props = new MediaProperties();
        props.setConnectTimeout(Duration.ofSeconds(5));
        props.setReadTimeout(Duration.ofSeconds(15));
        props.setUploadClaimStaleSeconds(20);
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] {}));
        props.setUploadClaimStaleSeconds(21);
        assertDoesNotThrow(() -> props.validate(new String[] {}));
    }

    @Test
    void unknownProviderFailsFast() {
        var props = new MediaProperties();
        props.setProvider("s3");
        assertThrows(IllegalStateException.class,
                () -> props.validate(new String[] {}));
    }
}
