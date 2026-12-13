package com.posadvance.platform.merchant.internal.excel;

import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.excel.ExcelTemplateApi;
import com.posadvance.platform.merchant.internal.repository.MerchantStoreAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Implementation thật của ExcelTemplateApi (BUG-001/F-04): mẫu Excel là dữ
 * liệu Merchant sở hữu lưu trong merchants_schema, không sinh file giả.
 *
 * <p>Mọi thao tác đều neo vào actor đã xác minh: Merchant của actor phải là
 * Merchant sở hữu Store (qua merchant_store_assignments ACTIVE) và sở hữu
 * mẫu/usage. Chưa cấu hình mẫu cho Store/Kind thì trả 404
 * EXCEL_TEMPLATE_NOT_CONFIGURED để consumer dừng xuất file thay vì dùng mẫu
 * không rõ nguồn. Checksum SHA-256 của bytes được kiểm lại khi đọc.</p>
 */
@Service
@RequiredArgsConstructor
public class ExcelTemplateService implements ExcelTemplateApi {

    private final ExcelTemplateVersionRepository versions;
    private final ExcelTemplateUsageRepository usages;
    private final MerchantStoreAssignmentRepository storeAssignments;
    private final CurrentActorContextProvider actors;

    private static BusinessException notFound(String code) {
        return new BusinessException(code, HttpStatus.NOT_FOUND);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Merchant của actor phải sở hữu Store đang ACTIVE; ngược lại che như không tồn tại. */
    private String requireActorMerchantForStore(String storeId) {
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || storeId == null || storeId.isBlank()
                || ("STORE".equals(actor.membershipScope()) && !storeId.equals(actor.storeId()))) {
            throw notFound("EXCEL_TEMPLATE_STORE_NOT_FOUND");
        }
        boolean owned = storeAssignments.findByStoreIdAndStatus(storeId, "ACTIVE").stream()
                .anyMatch(a -> actor.merchantId().equals(a.getMerchantId()));
        if (!owned) {
            throw notFound("EXCEL_TEMPLATE_STORE_NOT_FOUND");
        }
        return actor.merchantId();
    }

    private static boolean appliesToStore(ExcelTemplateVersionEntity v, String storeId) {
        return v.getStoreIds() != null && v.getStoreIds().contains(storeId);
    }

    private boolean effectiveAt(ExcelTemplateVersionEntity v, Instant now) {
        return v.getValidFrom() != null && !now.isBefore(v.getValidFrom())
                && (v.getValidTo() == null || now.isBefore(v.getValidTo()))
                && !versions.isArchivedAt(v.getId(), now);
    }

    private ExcelTemplateVersionEntity requireEffective(String merchantId, String storeId, Kind kind) {
        Instant now = Instant.now();
        return versions.findByMerchantIdAndKindOrderByRevisionDesc(merchantId, kind.name()).stream()
                .filter(v -> appliesToStore(v, storeId) && effectiveAt(v, now))
                .findFirst()
                .orElseThrow(() -> notFound("EXCEL_TEMPLATE_NOT_CONFIGURED"));
    }

    private static Version view(ExcelTemplateVersionEntity v) {
        if (!sha256(v.getBytes()).equals(v.getChecksum())) {
            throw new BusinessException("EXCEL_TEMPLATE_CHECKSUM_MISMATCH", HttpStatus.CONFLICT);
        }
        List<String> storeIds = List.copyOf(v.getStoreIds());
        return new Version(v.getId(), v.getFamilyId(), v.getRevision(), v.getMerchantId(),
                Kind.valueOf(v.getKind()), storeIds, v.getValidFrom(), v.getValidTo(),
                v.getFilename(), v.getChecksum(), v.getCreatedBy(), v.getCreatedAt(), v.getBytes());
    }

    @Override
    @Transactional(readOnly = true)
    public Version effective(String storeId, Kind kind) {
        if (kind == null) {
            throw new BusinessException("EXCEL_TEMPLATE_KIND_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String merchantId = requireActorMerchantForStore(storeId);
        return view(requireEffective(merchantId, storeId, kind));
    }

    @Override
    @Transactional
    public void recordUsage(Usage usage) {
        if (usage == null || usage.id() == null || usage.versionId() == null) {
            throw new BusinessException("EXCEL_TEMPLATE_USAGE_INVALID", HttpStatus.BAD_REQUEST);
        }
        String merchantId = requireActorMerchantForStore(usage.storeId());
        if (!merchantId.equals(usage.merchantId())) {
            throw notFound("EXCEL_TEMPLATE_USAGE_NOT_FOUND");
        }
        var version = versions.findById(usage.versionId())
                .filter(v -> merchantId.equals(v.getMerchantId()) && appliesToStore(v, usage.storeId()))
                .orElseThrow(() -> notFound("EXCEL_TEMPLATE_NOT_CONFIGURED"));
        if (!sha256(usage.bytes()).equals(usage.checksum())) {
            throw new BusinessException("EXCEL_TEMPLATE_CHECKSUM_MISMATCH", HttpStatus.CONFLICT);
        }
        // Idempotent theo usage id: ghi lại cùng bằng chứng không nhân đôi,
        // bằng chứng khác dưới cùng id bị từ chối.
        var existing = usages.findById(usage.id());
        if (existing.isPresent()) {
            var e = existing.get();
            if (e.getVersionId().equals(version.getId()) && e.getChecksum().equals(usage.checksum())
                    && merchantId.equals(e.getMerchantId()) && usage.storeId().equals(e.getStoreId())
                    && Objects.equals(e.getDataHash(), usage.dataHash())
                    && Objects.equals(e.getActorId(), usage.actorId())
                    && e.getBusinessRef().equals(usage.businessRef())) {
                return;
            }
            throw new BusinessException("EXCEL_TEMPLATE_USAGE_CONFLICT", HttpStatus.CONFLICT);
        }
        usages.save(ExcelTemplateUsageEntity.builder()
                .id(usage.id()).versionId(version.getId()).merchantId(merchantId)
                .storeId(usage.storeId()).businessRef(usage.businessRef())
                .dataHash(usage.dataHash()).actorId(usage.actorId()).at(usage.at())
                .checksum(usage.checksum()).bytes(usage.bytes()).build());
    }

    @Override
    @Transactional(readOnly = true)
    public Usage usage(UUID id, String storeId, String businessRef) {
        String merchantId = requireActorMerchantForStore(storeId);
        var e = usages.findByIdAndMerchantIdAndStoreIdAndBusinessRef(id, merchantId, storeId, businessRef)
                .orElseThrow(() -> notFound("EXCEL_TEMPLATE_USAGE_NOT_FOUND"));
        if (!sha256(e.getBytes()).equals(e.getChecksum())) {
            throw new BusinessException("EXCEL_TEMPLATE_CHECKSUM_MISMATCH", HttpStatus.CONFLICT);
        }
        return new Usage(e.getId(), e.getVersionId(), e.getMerchantId(), e.getStoreId(),
                e.getBusinessRef(), e.getDataHash(), e.getActorId(), e.getAt(),
                e.getChecksum(), e.getBytes());
    }

    @Override
    @Transactional(readOnly = true)
    public void requireUsable(UUID versionId, String storeId, Kind kind) {
        String merchantId = requireActorMerchantForStore(storeId);
        var v = versions.findById(versionId)
                .filter(x -> merchantId.equals(x.getMerchantId())
                        && kind != null && kind.name().equals(x.getKind())
                        && appliesToStore(x, storeId) && effectiveAt(x, Instant.now()))
                .orElseThrow(() -> notFound("EXCEL_TEMPLATE_NOT_CONFIGURED"));
        view(v);
    }
}
