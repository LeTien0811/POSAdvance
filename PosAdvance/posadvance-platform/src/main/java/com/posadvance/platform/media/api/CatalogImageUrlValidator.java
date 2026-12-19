package com.posadvance.platform.media.api;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.posadvance.platform.common.exception.BusinessException;

/**
 * Gác URL ảnh cũ hiển thị read-only cho Đợt 3B: null/trống thành null,
 * còn lại bắt buộc https, host không rỗng, không userinfo, tối đa
 * 1024 ký tự. Backend không bao giờ tự fetch URL (chống SSRF). Ảnh
 * mới không đi qua đường dán URL, chỉ từ upload xác minh media_asset.
 */
@Component
public class CatalogImageUrlValidator {

    public String validate(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return null;
        }
        String url = rawUrl.trim();
        if (url.length() > 1024) {
            throw invalid();
        }
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException ex) {
            throw invalid();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null || uri.getHost().isBlank()
                || uri.getUserInfo() != null) {
            throw invalid();
        }
        return url;
    }

    private BusinessException invalid() {
        return new BusinessException(
                "URL ảnh không hợp lệ: chỉ chấp nhận https tối đa 1024 ký tự",
                HttpStatus.BAD_REQUEST, "MEDIA_IMAGE_URL_INVALID");
    }
}
