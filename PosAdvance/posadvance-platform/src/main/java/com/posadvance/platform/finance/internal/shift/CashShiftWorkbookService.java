package com.posadvance.platform.finance.internal.shift;

import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.security.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CashShiftWorkbookService {
    private final CashShiftService shifts;
    private final CashShiftStore store;
    private final CashCountWorkbook workbook;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.merchant.api.excel.ExcelTemplateApi> templatesProvider;

    /**
     * Lấy bean ExcelTemplateApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 EXCEL_TEMPLATE_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.merchant.api.excel.ExcelTemplateApi templates() {
        com.posadvance.platform.merchant.api.excel.ExcelTemplateApi provider = templatesProvider == null ? null : templatesProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("EXCEL_TEMPLATE_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final com.posadvance.platform.common.context.CurrentActorContextProvider actors;

    public record Download(String filename, String contentType, String base64) {
    }

    @Transactional
    public Download export(UUID id) {
        var s = shifts.readForExcel(id);
        if (s.transactions().size() + (s.cashPosition()==null?0:s.cashPosition().entries().size()) > 1000)
            throw CashShiftService.bad("Mẫu Excel hỗ trợ tối đa 1000 giao dịch; không xuất thiếu dòng");
        byte[] bytes;
        var historical = "LOCKED".equals(s.status()) ? store.lastWorkbook(id) : Optional.<byte[]>empty();
        if (historical.isPresent())
            bytes = historical.get();
        else {
            var template = templates().effective(s.storeId(),
                    com.posadvance.platform.merchant.api.excel.ExcelTemplateApi.Kind.SHIFT_CLOSE);
            var usageId = UUID.randomUUID();
            bytes = workbook.export(s, template.bytes(), template.id(), usageId);
            templates()
                    .recordUsage(new com.posadvance.platform.merchant.api.excel.ExcelTemplateApi.Usage(usageId, template.id(),
                            s.merchantId(), s.storeId(), s.id().toString(), s.revision() + ":" + s.evidenceHash(),
                            actors.current().keycloakUserId(), java.time.Instant.now(), hash(bytes), bytes));
        }
        return new Download("kiem-tien-" + id + ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                Base64.getEncoder().encodeToString(bytes));
    }

    @Transactional
    public CashShiftView upload(UUID id, byte[] bytes) {
        var s = shifts.readOwnOpenForWorkbook(id);
        String hash = hash(bytes);
        if (store.seenUpload(id, hash))
            return s;
        var cells = com.posadvance.platform.common.files.SafeXlsx.cells(bytes);
        UUID usageId;
        try {
            usageId = UUID.fromString(cells.get("D3"));
        } catch (RuntimeException ex) {
            throw CashShiftService.bad("Thiếu mã mẫu do server phát hành");
        }
        var usage = templates().usage(usageId, s.storeId(), s.id().toString());
        if (!usage.versionId().toString().equals(cells.get("D2"))
                || !usage.dataHash().equals(s.revision() + ":" + s.evidenceHash()))
            throw CashShiftService.conflict("Mẫu xuất không còn đúng phiên bản ca");
        var count = workbook.readIssued(bytes, s, usage.bytes());
        var result = shifts.countFromWorkbook(id, s.revision(), count.amount(), count.reason());
        store.upload(id, hash, result.cashierId(), usageId, bytes);
        return result;
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
