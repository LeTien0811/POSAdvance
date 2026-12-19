package com.posadvance.platform.media.internal.service;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.media.api.MediaAssetApi;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.repository.MediaAssetRepository;

import lombok.RequiredArgsConstructor;

/**
 * verifyAndAttach cho Đợt 3B (mục 5.5 kế hoạch). Chạy trong
 * transaction của caller khi có (lưu sản phẩm), khóa FOR UPDATE.
 * Adopt mẫu SYSTEM chỉ kế thừa secure_url read-only publicId=null,
 * không gọi API này lên media_asset đã gắn mẫu gốc/initial product.
 */
@Service
@RequiredArgsConstructor
public class MediaAssetApiImpl implements MediaAssetApi {

    private final MediaAssetRepository repository;

    @Override
    @Transactional
    public AttachedMedia verifyAndAttach(String domain, String merchantId,
            String publicId, String entityType, String entityId) {
        if (isBlank(domain) || isBlank(publicId)
                || isBlank(entityType) || isBlank(entityId)) {
            throw new MediaUploadException("Thiếu thông tin gắn ảnh",
                    HttpStatus.BAD_REQUEST, "MEDIA_ATTACH_INVALID");
        }
        MediaAsset asset = repository.findByPublicIdForUpdate(publicId.trim())
                .orElseThrow(this::notFound);
        boolean domainMatches = domain.trim().equals(asset.getDomain());
        boolean merchantMatches = MediaAsset.DOMAIN_SYSTEM.equals(asset.getDomain())
                ? merchantId == null
                : merchantId != null && merchantId.trim().equals(asset.getMerchantId());
        if (!domainMatches || !merchantMatches) {
            // Không lộ tồn tại của tenant/miền khác, không đổi trạng thái.
            throw notFound();
        }
        switch (asset.getStatus()) {
            case MediaAsset.STATUS_UNATTACHED -> {
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                asset.setStatus(MediaAsset.STATUS_ATTACHED);
                asset.setAttachedEntityType(entityType.trim());
                asset.setAttachedEntityId(entityId.trim());
                asset.setAttachedAt(now);
                asset.setUpdatedAt(now);
                repository.save(asset);
                return new AttachedMedia(asset.getPublicId(), asset.getSecureUrl());
            }
            case MediaAsset.STATUS_ATTACHED -> {
                if (entityType.trim().equals(asset.getAttachedEntityType())
                        && entityId.trim().equals(asset.getAttachedEntityId())) {
                    // Lưu lại form cùng entity: idempotent.
                    return new AttachedMedia(asset.getPublicId(), asset.getSecureUrl());
                }
                throw new MediaUploadException(
                        "Ảnh đã được gắn cho đối tượng khác",
                        HttpStatus.CONFLICT, "MEDIA_ASSET_ALREADY_ATTACHED");
            }
            default -> throw new MediaUploadException(
                    "Ảnh chưa sẵn sàng để gắn",
                    HttpStatus.CONFLICT, "MEDIA_ASSET_NOT_READY");
        }
    }

    private MediaUploadException notFound() {
        return new MediaUploadException("Không tìm thấy ảnh",
                HttpStatus.NOT_FOUND, "MEDIA_ASSET_NOT_FOUND");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
