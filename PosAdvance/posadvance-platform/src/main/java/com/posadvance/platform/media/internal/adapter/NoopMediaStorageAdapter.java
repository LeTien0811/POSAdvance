package com.posadvance.platform.media.internal.adapter;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.media.internal.port.MediaStorageException;
import com.posadvance.platform.media.internal.port.MediaStoragePort;

/**
 * Adapter noop chỉ cho test/local (MediaProperties fail-fast ở profile
 * vận hành). Fail-closed 503, tuyệt đối không sinh URL giả rồi ghi
 * media_asset như ảnh thật.
 */
@Component
@ConditionalOnProperty(name = "app.media.provider", havingValue = "noop",
        matchIfMissing = true)
public class NoopMediaStorageAdapter implements MediaStoragePort {

    @Override
    public StoredMediaResult uploadImage(MediaUploadCommand command) {
        throw new MediaStorageException("PROVIDER_NOT_CONFIGURED",
                HttpStatus.SERVICE_UNAVAILABLE,
                "Dịch vụ lưu trữ ảnh chưa được cấu hình");
    }
}
