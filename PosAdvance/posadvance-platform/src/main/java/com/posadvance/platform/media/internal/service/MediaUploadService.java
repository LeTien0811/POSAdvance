package com.posadvance.platform.media.internal.service;

import java.io.IOException;
import java.net.URI;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.media.internal.config.MediaProperties;
import com.posadvance.platform.media.internal.dto.MediaUploadResponse;
import com.posadvance.platform.media.internal.entity.MediaAsset;
import com.posadvance.platform.media.internal.port.MediaStorageException;
import com.posadvance.platform.media.internal.port.MediaStoragePort;
import com.posadvance.platform.media.internal.port.MediaStoragePort.MediaUploadCommand;
import com.posadvance.platform.media.internal.port.MediaStoragePort.StoredMediaResult;
import com.posadvance.platform.media.internal.service.ImageContentValidator.ParsedImage;
import com.posadvance.platform.media.internal.service.MediaUploadTxService.Tx1Outcome;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Điều phối upload ảnh sản phẩm hai miền (mục 4.2/5 kế hoạch):
 * validate không khóa DB -&gt; TX1 giữ chỗ sinh public_id -&gt; gọi
 * provider ngoài transaction -&gt; TX2 chốt có điều kiện claim_token.
 * merchantId chỉ lấy từ WorkingContext đã xác thực; mọi
 * merchantId/domain/publicId client gửi đều bị bỏ qua.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MediaUploadService {

    private static final Pattern IDEMPOTENCY_KEY_PATTERN =
            Pattern.compile("[A-Za-z0-9._:-]{1,128}");

    private final CurrentActorContextProvider actorProvider;
    private final ImageContentValidator imageValidator;
    private final MediaUploadTxService txService;
    private final MediaStoragePort storagePort;
    private final MediaProperties properties;

    public record UploadResult(MediaUploadResponse response, HttpStatus status) {
    }

    /** POST /api/v1/system/media/product-images: actor miền SYSTEM. */
    public UploadResult uploadSystemImage(MultipartFile file, String idempotencyKey) {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || isBlank(actor.membershipId())) {
            throw denied();
        }
        return upload(MediaAsset.DOMAIN_SYSTEM, null, actor.membershipId(),
                file, idempotencyKey);
    }

    /**
     * POST /api/v1/media/product-images: Customer ở WorkingContext
     * đúng MERCHANT; GROUP/STORE bị 403 ở Backend.
     */
    public UploadResult uploadMerchantImage(MultipartFile file, String idempotencyKey) {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || isBlank(actor.membershipId())) {
            throw denied();
        }
        String scope = actor.membershipScope() == null
                ? "" : actor.membershipScope().trim().toUpperCase(Locale.ROOT);
        boolean merchantContext = "MERCHANT".equals(scope) || "BUSINESS".equals(scope)
                || (scope.isEmpty() && actor.membershipDomain() == MembershipDomain.MERCHANT);
        if (!merchantContext || isBlank(actor.merchantId())) {
            throw new MediaUploadException(
                    "Chỉ upload ảnh sản phẩm ở ngữ cảnh Chuỗi Kinh Doanh; "
                            + "chuyển ngữ cảnh rồi thử lại",
                    HttpStatus.FORBIDDEN, "MEDIA_CONTEXT_FORBIDDEN");
        }
        return upload(MediaAsset.DOMAIN_MERCHANT, actor.merchantId().trim(),
                actor.membershipId(), file, idempotencyKey);
    }

    private UploadResult upload(String domain, String merchantId, String actorId,
            MultipartFile file, String rawIdempotencyKey) {
        String idempotencyKey = validateIdempotencyKey(rawIdempotencyKey);
        byte[] content = readFile(file);
        ParsedImage parsed = imageValidator.validate(content);
        String fingerprint = sha256Hex(content);
        String correlationId = UUID.randomUUID().toString();

        Tx1Outcome tx1;
        try {
            tx1 = txService.beginUpload(domain, merchantId, actorId,
                    idempotencyKey, fingerprint, parsed, content.length, correlationId);
        } catch (DataIntegrityViolationException ex) {
            // Race partial unique còn sót ngoài advisory lock: đọc lại
            // dòng thắng, áp replay/409 thay vì 500 trần.
            Tx1Outcome winner = txService.readIdempotentWinner(domain, merchantId,
                    actorId, idempotencyKey, fingerprint);
            if (winner == null) {
                throw new MediaUploadException(
                        "Ảnh đang được xử lý, vui lòng thử lại sau",
                        HttpStatus.CONFLICT, "MEDIA_UPLOAD_IN_PROGRESS",
                        java.time.Instant.now().plusSeconds(1));
            }
            return new UploadResult(toResponse(winner, true), HttpStatus.OK);
        }
        if (tx1.replay()) {
            return new UploadResult(toResponse(tx1, true), HttpStatus.OK);
        }

        StoredMediaResult stored;
        try {
            stored = storagePort.uploadImage(new MediaUploadCommand(
                    tx1.publicId(), content, parsed.mimeType(),
                    tx1.overwrite(), correlationId));
        } catch (MediaStorageException ex) {
            markFailedQuietly(tx1, ex.failureCode(), correlationId);
            throw new MediaUploadException(ex.getMessage(), ex.httpStatus(),
                    ex.failureCode());
        }

        String mismatch = verifyProviderResult(tx1, parsed, stored);
        if (mismatch != null) {
            log.warn("media provider mismatch correlationId={} publicId={} providerPublicId={} reason={}",
                    correlationId, tx1.publicId(),
                    stored == null ? null : stored.publicId(), mismatch);
            markFailedQuietly(tx1, "PROVIDER_RESPONSE_MISMATCH", correlationId);
            throw new MediaUploadException(
                    "Dịch vụ lưu trữ ảnh trả dữ liệu không khớp, vui lòng thử lại",
                    HttpStatus.BAD_GATEWAY, "PROVIDER_RESPONSE_MISMATCH");
        }

        int updated;
        try {
            updated = txService.markUnattached(tx1.assetId(), tx1.claimToken(),
                    stored.secureUrl(), stored.width(), stored.height());
        } catch (RuntimeException ex) {
            // Provider đã lưu file nhưng TX2 lỗi DB: dòng giữ UPLOADING
            // với public_id đã biết, retry sau ngưỡng treo thu hồi lấy
            // lại secure_url. Không báo thành công khi chưa ghi sổ.
            log.error("media tx2 failed correlationId={} domain={} merchantId={} publicId={}",
                    correlationId, domain, merchantId, tx1.publicId(), ex);
            throw new MediaUploadException(
                    "Chưa ghi được sổ đăng ký ảnh, vui lòng thử lại sau ít phút",
                    HttpStatus.SERVICE_UNAVAILABLE, "MEDIA_TX2_FAILED");
        }
        if (updated == 0) {
            // Claim đã bị thu hồi: đọc lại, không ghi đè claim mới.
            Tx1Outcome current = txService.readAsset(tx1.assetId());
            if (current != null
                    && (MediaAsset.STATUS_UNATTACHED.equals(current.status())
                            || MediaAsset.STATUS_ATTACHED.equals(current.status()))) {
                return new UploadResult(toResponse(current, true), HttpStatus.OK);
            }
            throw new MediaUploadException(
                    "Ảnh đang được xử lý, vui lòng thử lại sau",
                    HttpStatus.CONFLICT, "MEDIA_UPLOAD_IN_PROGRESS",
                    java.time.Instant.now().plusSeconds(1));
        }

        log.info("media upload done correlationId={} domain={} publicId={} bytes={} width={} height={} reclaim={}",
                correlationId, domain, tx1.publicId(), content.length,
                stored.width(), stored.height(), tx1.reclaim());
        var response = new MediaUploadResponse(tx1.publicId(), stored.secureUrl(),
                parsed.mimeType(), content.length, stored.width(), stored.height(),
                MediaAsset.STATUS_UNATTACHED, false);
        return new UploadResult(response,
                tx1.reclaim() ? HttpStatus.OK : HttpStatus.CREATED);
    }

    /**
     * Đối chiếu result provider trước TX2. Kích thước chấp nhận khớp
     * header hoặc đảo chiều (w,h)-&gt;(h,w) do EXIF Orientation của
     * ảnh dọc điện thoại; lưu kích thước cuối cùng provider trả.
     * Trả null khi khớp, ngược lại mã lý do lệch (không chứa secret).
     */
    private String verifyProviderResult(Tx1Outcome tx1, ParsedImage parsed,
            StoredMediaResult stored) {
        if (stored == null) {
            return "null_result";
        }
        if (!tx1.publicId().equals(stored.publicId())) {
            return "public_id";
        }
        if (!isExpectedSecureUrl(stored.secureUrl())) {
            return "secure_url";
        }
        if (!formatMatches(parsed.mimeType(), stored.format())) {
            return "format";
        }
        boolean same = stored.width() == parsed.width()
                && stored.height() == parsed.height();
        boolean swapped = stored.width() == parsed.height()
                && stored.height() == parsed.width();
        if (!same && !swapped) {
            return "dimensions";
        }
        if (stored.bytes() <= 0) {
            return "bytes";
        }
        return null;
    }

    private boolean isExpectedSecureUrl(String secureUrl) {
        if (secureUrl == null || secureUrl.length() > 1024) {
            return false;
        }
        URI uri;
        try {
            uri = URI.create(secureUrl);
        } catch (IllegalArgumentException ex) {
            return false;
        }
        String cloudName = properties.getCloudName() == null
                ? "" : properties.getCloudName().trim();
        return "https".equalsIgnoreCase(uri.getScheme())
                && "res.cloudinary.com".equalsIgnoreCase(uri.getHost())
                && uri.getPath() != null
                && uri.getPath().startsWith("/" + cloudName + "/image/upload/");
    }

    private boolean formatMatches(String mimeType, String format) {
        if (format == null) {
            return false;
        }
        return switch (mimeType) {
            case "image/jpeg" -> format.equalsIgnoreCase("jpg")
                    || format.equalsIgnoreCase("jpeg");
            case "image/png" -> format.equalsIgnoreCase("png");
            case "image/webp" -> format.equalsIgnoreCase("webp");
            default -> false;
        };
    }

    private void markFailedQuietly(Tx1Outcome tx1, String failureCode,
            String correlationId) {
        try {
            txService.markFailed(tx1.assetId(), tx1.claimToken(), failureCode);
        } catch (RuntimeException ex) {
            log.error("media mark failed error correlationId={} publicId={} failureCode={}",
                    correlationId, tx1.publicId(), failureCode, ex);
        }
    }

    private MediaUploadResponse toResponse(Tx1Outcome outcome, boolean replayed) {
        return new MediaUploadResponse(outcome.publicId(), outcome.secureUrl(),
                outcome.mimeType(), outcome.byteSize(), outcome.width(),
                outcome.height(), outcome.status(), replayed);
    }

    private String validateIdempotencyKey(String raw) {
        if (raw == null) {
            return null;
        }
        String key = raw.trim();
        if (key.isEmpty()) {
            return null;
        }
        if (!IDEMPOTENCY_KEY_PATTERN.matcher(key).matches()) {
            throw new MediaUploadException(
                    "Idempotency-Key không hợp lệ",
                    HttpStatus.BAD_REQUEST, "MEDIA_IDEMPOTENCY_KEY_INVALID");
        }
        return key;
    }

    private byte[] readFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new MediaUploadException("Thiếu file ảnh",
                    HttpStatus.BAD_REQUEST, "MEDIA_FILE_REQUIRED");
        }
        if (file.getSize() > properties.getMaxFileBytes()) {
            throw new MediaUploadException("File ảnh vượt quá dung lượng cho phép",
                    HttpStatus.PAYLOAD_TOO_LARGE, "MEDIA_FILE_TOO_LARGE");
        }
        try {
            return file.getBytes();
        } catch (IOException ex) {
            throw new MediaUploadException("Không đọc được file ảnh",
                    HttpStatus.BAD_REQUEST, "MEDIA_FILE_UNREADABLE");
        }
    }

    private String sha256Hex(byte[] content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 không khả dụng", ex);
        }
    }

    private BusinessException denied() {
        return new MediaUploadException(
                "Bạn không có quyền upload ảnh ở ngữ cảnh này",
                HttpStatus.FORBIDDEN, "MEDIA_ACCESS_DENIED");
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
