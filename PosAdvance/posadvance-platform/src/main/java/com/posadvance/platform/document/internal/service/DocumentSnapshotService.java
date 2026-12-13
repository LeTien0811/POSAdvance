package com.posadvance.platform.document.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Snapshot chứng từ bất biến: SHA-256 trên nội dung chuẩn hóa (chỉ là dấu vết
 * toàn vẹn, không phải chữ ký số/mã hóa) và kiểm tra phạm vi tải xuống.
 */
public final class DocumentSnapshotService {

    private DocumentSnapshotService() {}

    public record Snapshot(String sha256, int byteSize) {}

    public static Snapshot snapshot(String canonicalContent) {
        if (canonicalContent == null || canonicalContent.isBlank()) {
            throw new BusinessException("DOCUMENT_SNAPSHOT_EMPTY: Nội dung snapshot rỗng");
        }
        byte[] bytes = canonicalContent.getBytes(StandardCharsets.UTF_8);
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            return new Snapshot(hash, bytes.length);
        } catch (NoSuchAlgorithmException e) {
            throw new BusinessException("DOCUMENT_SNAPSHOT_UNAVAILABLE: SHA-256 không khả dụng");
        }
    }

    public static boolean matches(String canonicalContent, String expectedSha256) {
        return expectedSha256 != null && snapshot(canonicalContent).sha256().equalsIgnoreCase(expectedSha256);
    }

    /** Tải xuống chỉ trong đúng Merchant (và Store nếu chứng từ gắn Store). */
    public static void requireDownloadScope(String actorMerchantId, String actorStoreId,
                                            String documentMerchantId, String documentStoreId) {
        if (actorMerchantId == null || !actorMerchantId.equals(documentMerchantId)) {
            throw new BusinessException("DOCUMENT_SCOPE_DENIED: Chứng từ ngoài phạm vi Merchant");
        }
        if (documentStoreId != null && !documentStoreId.equals(actorStoreId)) {
            throw new BusinessException("DOCUMENT_SCOPE_DENIED: Chứng từ ngoài phạm vi Store");
        }
    }
}
