package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.CreateJournalLineCommand;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.accounting.api.SalesPostingApi;
import com.posadvance.platform.accounting.internal.exception.DuplicateBusinessPostingException;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Định khoản bán hàng thu tiền ngay (bản giới hạn, mapping DEC-ACC-03 sau):
 * Nợ 1111/1121 = tổng thu; Có 5111 doanh thu chưa VAT; Có 33311 VAT đầu ra.
 *
 * DEC-ACC-02 — tính toàn vẹn nghĩa vụ ghi sổ:
 * 1) Chỉ khi ACCOUNTING hiệu lực với Merchant mới tạo nghĩa vụ; chưa kích
 * hoạt thì không nghĩa vụ, không ghi sổ. Có COA thôi chưa đủ quyền ghi sổ.
 * 2) Nghĩa vụ PENDING ghi nguyên tử trong transaction thanh toán của caller;
 * lỗi lưu nghĩa vụ KHÔNG bị nuốt — ném ra để transaction nghiệp vụ rollback,
 * tránh commit đơn mà mất nghĩa vụ.
 * 3) Ghi sổ chạy ở ranh giới cô lập: PostingService.postJournal là
 * REQUIRES_NEW (đã verify), nên lỗi ghi sổ không đánh dấu rollback-only
 * transaction thanh toán; kết quả POSTED/FAILED cập nhật ở transaction
 * riêng (REQUIRES_NEW qua TransactionTemplate).
 * 4) POSTED luôn kèm journal_id thật; trùng businessPostingKey thì tra
 * bút toán hiện có. Không bao giờ hạ POSTED xuống FAILED (guard status).
 * 5) recognition_date gốc được lưu và dùng lại khi retry.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SalesPostingServiceImpl implements SalesPostingApi {

    private final PostingService postingService;
    private final JdbcTemplate jdbcTemplate;
    private final GroupCapabilityApi groupCapabilityApi;
    private final OrganizationBranchApi organizationBranchApi;
    private final PlatformTransactionManager transactionManager;
    private final SalesPostingAccountMappingResolver mappingResolver;

    @Override
    public void postPaidSale(String merchantId, String storeId, String orderId,
            BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
            boolean cashPayment, String actorId, LocalDate recognitionDate) {
        postPaidSale(merchantId, storeId, orderId, totalAmount, taxableBase, vatAmount,
                cashPayment, actorId, recognitionDate, null);
    }

    @Override
    public void postPaidSale(String merchantId, String storeId, String orderId,
            BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
            boolean cashPayment, String actorId, LocalDate recognitionDate,
            BigDecimal cogsAmount) {
        postSaleInternal(merchantId, storeId, orderId, "SALE:" + orderId + ":PRIMARY",
                "PAID", totalAmount, vatAmount, cashPayment, actorId, recognitionDate,
                cogsAmount, null);
    }

    @Override
    public void postReceivableSale(String merchantId, String storeId, String orderId,
            BigDecimal totalAmount, BigDecimal taxableBase, BigDecimal vatAmount,
            String actorId, LocalDate recognitionDate,
            BigDecimal cogsAmount, String customerId) {
        // Bán ghi nợ dùng cùng event key bán hàng: một đơn chỉ một bút toán
        // doanh thu, dù thu tiền ngay hay ghi nợ rồi trả sau.
        postSaleInternal(merchantId, storeId, orderId, "SALE:" + orderId + ":PRIMARY",
                "RECEIVABLE", totalAmount, vatAmount, false, actorId, recognitionDate,
                cogsAmount, customerId);
    }

    @Override
    public void postDebtRepayment(String merchantId, String customerId,
            BigDecimal amount, boolean cashPayment, String actorId,
            LocalDate recognitionDate, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new IllegalArgumentException("Thiếu idempotencyKey trả nợ");
        postSaleInternal(merchantId, null, customerId, "DEBT_REPAY:" + idempotencyKey,
                "REPAYMENT", amount, null, cashPayment, actorId, recognitionDate,
                null, customerId);
    }

    @Override
    public void postDebtRepaymentForObligation(String merchantId, String customerId,
            String orderId, String chargeEntryId,
            BigDecimal amount, boolean cashPayment, String actorId,
            LocalDate recognitionDate, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank() || chargeEntryId == null)
            throw new IllegalArgumentException("Thiếu idempotencyKey/khoản nợ gốc trả nợ");
        // Provenance gốc: policy của nghĩa vụ bán ghi nợ SALE:{order}:PRIMARY.
        // Không có nghĩa vụ gốc (ghi nợ thủ công/ACCOUNTING chưa hiệu lực khi
        // bán) thì explicitPolicyVersion=null -> mapping tại ngày thu.
        String explicitPolicyVersion = null;
        boolean useExplicitPolicy = false;
        if (orderId != null) {
            var rows = jdbcTemplate.query(
                    "SELECT policy_version, recognition_date FROM accounting_schema.posting_obligations "
                            + "WHERE merchant_id=? AND event_key=?",
                    (rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, LocalDate.class) },
                    merchantId, "SALE:" + orderId + ":PRIMARY");
            if (!rows.isEmpty()) {
                useExplicitPolicy = true;
                explicitPolicyVersion = (String) rows.get(0)[0];
                if (explicitPolicyVersion == null && rows.get(0)[1] != null)
                    explicitPolicyVersion = mappingResolver
                            .resolve(merchantId, (LocalDate) rows.get(0)[1]).policyVersion();
            }
        }
        postSaleInternal(merchantId, null, customerId, "DEBT_REPAY:" + idempotencyKey,
                "REPAYMENT", amount, null, cashPayment, actorId, recognitionDate,
                null, customerId, useExplicitPolicy, explicitPolicyVersion);
    }

    @Override
    public void postSalesReturnRecognition(String merchantId, String storeId, String returnCaseId,
            String orderId, BigDecimal approvedAmount, BigDecimal vatAmount,
            BigDecimal cogsReversal, String actorId, LocalDate recognitionDate) {
        // Provenance: policy của nghĩa vụ bán gốc nếu có, không trôi theo mapping hiện
        // hành.
        String[] prov = originalPolicy(merchantId, "SALE:" + orderId + ":PRIMARY");
        postSaleInternal(merchantId, storeId, returnCaseId, "RETURN:" + returnCaseId + ":RECOGNITION",
                "RETURN_RECOGNITION", approvedAmount, vatAmount, true, actorId, recognitionDate,
                cogsReversal, null, prov != null, prov == null ? null : prov[0]);
    }

    @Override
    public void postSalesReturnSettlement(String merchantId, String storeId, String returnCaseId,
            BigDecimal amount, boolean cashPayment, String actorId, LocalDate recognitionDate) {
        String[] prov = originalPolicy(merchantId, "RETURN:" + returnCaseId + ":RECOGNITION");
        postSaleInternal(merchantId, storeId, returnCaseId, "RETURN:" + returnCaseId + ":SETTLEMENT",
                "RETURN_SETTLEMENT", amount, null, cashPayment, actorId, recognitionDate,
                null, null, prov != null, prov == null ? null : prov[0]);
    }

    @Override
    public void postSalesReturnCogsReversal(String merchantId, String storeId, String returnCaseId,
            String returnItemId, String orderId, BigDecimal cogsAmount,
            String actorId, LocalDate recognitionDate) {
        if (cogsAmount == null || cogsAmount.signum() <= 0)
            return;
        String[] prov = originalPolicy(merchantId, "SALE:" + orderId + ":PRIMARY");
        postSaleInternal(merchantId, storeId, returnCaseId,
                "RETURN:" + returnCaseId + ":COGS:" + returnItemId,
                "RETURN_COGS_REVERSAL", cogsAmount, null, true, actorId, recognitionDate,
                cogsAmount, null, prov != null, prov == null ? null : prov[0]);
    }

    @Override
    public void postSalesReturnDebtSettlement(String merchantId, String storeId, String returnCaseId,
            BigDecimal amount, String actorId, LocalDate recognitionDate) {
        String[] prov = originalPolicy(merchantId, "RETURN:" + returnCaseId + ":RECOGNITION");
        postSaleInternal(merchantId, storeId, returnCaseId, "RETURN:" + returnCaseId + ":DEBT_SETTLEMENT",
                "RETURN_DEBT_SETTLEMENT", amount, null, true, actorId, recognitionDate,
                null, null, prov != null, prov == null ? null : prov[0]);
    }

    /** policy_version snapshot của nghĩa vụ gốc; null nếu không có nghĩa vụ gốc. */
    private String[] originalPolicy(String merchantId, String eventKey) {
        var rows = jdbcTemplate.query(
                "SELECT policy_version, recognition_date FROM accounting_schema.posting_obligations "
                        + "WHERE merchant_id=? AND event_key=?",
                (rs, i) -> new Object[] { rs.getString(1), rs.getObject(2, LocalDate.class) },
                merchantId, eventKey);
        if (rows.isEmpty())
            return null;
        String v = (String) rows.get(0)[0];
        if (v == null && rows.get(0)[1] != null)
            v = mappingResolver.resolve(merchantId, (LocalDate) rows.get(0)[1]).policyVersion();
        return new String[] { v };
    }

    private void postSaleInternal(String merchantId, String storeId, String sourceId,
            String eventKey, String settlementType,
            BigDecimal totalAmount, BigDecimal vatAmount,
            boolean cashPayment, String actorId, LocalDate recognitionDate,
            BigDecimal cogsAmount, String customerId) {
        postSaleInternal(merchantId, storeId, sourceId, eventKey, settlementType,
                totalAmount, vatAmount, cashPayment, actorId, recognitionDate,
                cogsAmount, customerId, false, null);
    }

    private void postSaleInternal(String merchantId, String storeId, String sourceId,
            String eventKey, String settlementType,
            BigDecimal totalAmount, BigDecimal vatAmount,
            boolean cashPayment, String actorId, LocalDate recognitionDate,
            BigDecimal cogsAmount, String customerId,
            boolean useExplicitPolicy, String explicitPolicyVersion) {
        if (totalAmount == null || totalAmount.signum() <= 0)
            return;
        if (!accountingEffective(merchantId, storeId)) {
            // ACCOUNTING chưa hiệu lực: bán hàng bình thường, không nghĩa vụ.
            return;
        }
        LocalDate recognition = recognitionDate == null
                ? LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"))
                : recognitionDate;
        // Snapshot policy_version của mapping hiệu lực tại ngày ghi nhận để
        // retry ghi đúng phiên bản gốc (trước đây biến policyVersion chưa
        // được khai báo trong postPaidSale — lỗi compile tiềm ẩn).
        String policyVersion = useExplicitPolicy ? explicitPolicyVersion
                : mappingResolver.resolve(merchantId, recognition).policyVersion();

        // Bước 1: nghĩa vụ PENDING nguyên tử cùng transaction nghiệp vụ.
        // Không catch: lưu thất bại phải làm rollback cả giao dịch nguồn.
        insertPendingObligation(merchantId, storeId, sourceId, eventKey, recognition,
                totalAmount, vatAmount, cashPayment, actorId, policyVersion, cogsAmount,
                settlementType, customerId);

        // Bước 2 chạy SAU khi transaction nghiệp vụ commit (xem ghi chú
        // DEC-ACC-02): chỉ ghi sổ từ snapshot đã persist, không từ payload.
        Runnable posting = () -> executeFromPersistedSnapshot(merchantId, storeId, sourceId, eventKey,
                totalAmount, vatAmount, cashPayment, recognition, cogsAmount, settlementType);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    posting.run();
                }
            });
        } else {
            posting.run();
        }
    }

    @Override
    public String retryObligation(String merchantId, UUID obligationId, String actorId) {
        // Merchant-scoped: nghĩa vụ của Merchant khác coi như không tồn tại.
        var rows = jdbcTemplate.query("""
                SELECT event_key, store_id, source_id, status FROM accounting_schema.posting_obligations
                WHERE id = ? AND merchant_id = ?
                """, (rs, i) -> new String[] { rs.getString("event_key"), rs.getString("store_id"),
                rs.getString("source_id"), rs.getString("status") }, obligationId, merchantId);
        if (rows.isEmpty())
            return null;
        String[] r = rows.get(0);
        if ("POSTED".equals(r[3]))
            return "POSTED"; // trạng thái cuối, idempotent
        // Mỗi lần retry chỉ tăng retry_count ĐÚNG MỘT lần tại đây; markFailed
        // không tăng nữa (trước đây retry thất bại bị đếm hai lần). Audit ai
        // retry được NỐI vào failure_reason, giữ nguyên lý do lỗi gốc để đối
        // soát — không ghi đè. (Chưa verify audit service dùng chung nên
        // không invent contract.)
        requiresNew().executeWithoutResult(tx -> jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET retry_count = retry_count + 1,
                    failure_reason = CASE
                        WHEN failure_reason IS NULL OR failure_reason = ''
                            THEN 'Retry bởi ' || ?
                        ELSE failure_reason || ' | Retry bởi ' || ? END,
                    updated_at = now()
                WHERE id = ? AND status <> 'POSTED'
                """, actorId, actorId, obligationId));
        ObligationSnapshot snap = loadPersistedSnapshot(r[0]);
        if (snap == null || snap.totalAmount() == null || snap.cashPayment() == null
                || snap.recognitionDate() == null) {
            // Thiếu snapshot: từ chối dựng lại từ Order mutable.
            markFailed(r[0], "Thiếu snapshot bất biến, không retry tự động; cần đối soát thủ công");
            return "FAILED";
        }
        executePosting(merchantId, r[1], r[2], r[0], snap.totalAmount(), snap.vatAmount(),
                snap.cashPayment(), actorId, snap.recognitionDate(), snap.policyVersion(), snap.cogsAmount(),
                snap.settlementType());
        ObligationSnapshot after = loadPersistedSnapshot(r[0]);
        return after == null ? "FAILED" : after.status();
    }

    /** Snapshot bất biến đọc từ posting_obligations — nguồn sự thật khi ghi sổ. */
    private record ObligationSnapshot(String status, LocalDate recognitionDate,
            BigDecimal totalAmount, BigDecimal vatAmount,
            Boolean cashPayment, String actorId, String policyVersion, BigDecimal cogsAmount,
            String settlementType, String customerId) {
    }

    private ObligationSnapshot loadPersistedSnapshot(String eventKey) {
        var rows = jdbcTemplate.query(
                """
                        SELECT status, recognition_date, total_amount, vat_amount, cash_payment, actor_id, policy_version, cogs_amount, settlement_type, customer_id
                        FROM accounting_schema.posting_obligations WHERE event_key = ?
                        """,
                (rs, i) -> new ObligationSnapshot(
                        rs.getString("status"),
                        rs.getObject("recognition_date", LocalDate.class),
                        rs.getBigDecimal("total_amount"),
                        rs.getBigDecimal("vat_amount"),
                        (Boolean) rs.getObject("cash_payment"),
                        rs.getString("actor_id"), rs.getString("policy_version"), rs.getBigDecimal("cogs_amount"),
                        rs.getString("settlement_type"), rs.getString("customer_id")),
                eventKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void executeFromPersistedSnapshot(String merchantId, String storeId, String orderId,
            String eventKey, BigDecimal requestTotal,
            BigDecimal requestVat, boolean requestCash,
            LocalDate requestRecognition, BigDecimal requestCogs,
            String requestSettlementType) {
        ObligationSnapshot snap = loadPersistedSnapshot(eventKey);
        if (snap == null) {
            // Không có nghĩa vụ đã persist thì không ghi sổ từ payload request.
            log.warn("Không tìm thấy nghĩa vụ ghi sổ eventKey={}", eventKey);
            return;
        }
        if ("POSTED".equals(snap.status()))
            return; // trạng thái cuối, không ghi lại
        if (snap.totalAmount() == null || snap.cashPayment() == null || snap.recognitionDate() == null) {
            // Nghĩa vụ lịch sử thiếu snapshot: KHÔNG dựng lại từ Order hiện
            // tại (có thể đã thay đổi); đánh FAILED để đối soát thủ công.
            markFailed(eventKey,
                    "Thiếu snapshot bất biến (total_amount/cash_payment/recognition_date), cần đối soát thủ công");
            return;
        }
        // Phát hiện payload xung đột với snapshot đầu tiên: ghi nhận để đối
        // soát nhưng vẫn ghi sổ theo snapshot đã persist (authoritative).
        boolean conflict = snap.totalAmount().compareTo(requestTotal) != 0
                || (requestVat == null) != (snap.vatAmount() == null)
                || (requestVat != null && snap.vatAmount() != null
                        && snap.vatAmount().compareTo(requestVat) != 0)
                || snap.cashPayment() != requestCash
                || !java.util.Objects.equals(
                        snap.settlementType() == null ? "PAID" : snap.settlementType(),
                        requestSettlementType)
                || !snap.recognitionDate().equals(requestRecognition);
        if (conflict) {
            log.warn("Payload xung đột snapshot nghĩa vụ eventKey={}: dùng snapshot đã lưu", eventKey);
            requiresNew().executeWithoutResult(tx -> jdbcTemplate.update(
                    """
                            UPDATE accounting_schema.posting_obligations
                            SET failure_reason = CASE
                                    WHEN failure_reason IS NULL OR failure_reason = ''
                                        THEN 'Payload xung đột snapshot đầu tiên; ghi sổ theo snapshot đã lưu'
                                    ELSE failure_reason || ' | Payload xung đột snapshot đầu tiên; ghi sổ theo snapshot đã lưu' END,
                                updated_at = now()
                            WHERE event_key = ? AND status <> 'POSTED'
                            """,
                    eventKey));
        }
        executePosting(merchantId, storeId, orderId, eventKey,
                snap.totalAmount(), snap.vatAmount(), snap.cashPayment(),
                snap.actorId(), snap.recognitionDate(), snap.policyVersion(), snap.cogsAmount(),
                snap.settlementType());
    }

    private void executePosting(String merchantId, String storeId, String orderId, String eventKey,
            BigDecimal totalAmount, BigDecimal vatAmount, boolean cashPayment,
            String actorId, LocalDate recognition, String policyVersion, BigDecimal cogsAmount,
            String settlementType) {
        BigDecimal vat = vatAmount == null ? BigDecimal.ZERO : vatAmount;
        BigDecimal revenue = totalAmount.subtract(vat);
        List<CreateJournalLineCommand> lines = new ArrayList<>();
        try {
            var mapping = mappingResolver.resolveVersion(merchantId, policyVersion, recognition);
            String settlement = settlementType == null ? "PAID" : settlementType;

            if (settlement.startsWith("RETURN_")) {
                // BCR-03: không đoán tài khoản giảm trừ/clearing theo chế độ kế toán.
                // Chưa cấu hình trong mapping versioned -> nghĩa vụ FAILED rõ lý do.
                if (mapping.salesReturnsAccount() == null || mapping.refundClearingAccount() == null)
                    throw new IllegalStateException(
                            "RETURN_MAPPING_NOT_CONFIGURED: cần salesReturnsAccountCode và refundClearingAccountCode trong mapping APPROVED");
                if ("RETURN_RECOGNITION".equals(settlement)) {
                    BigDecimal net = totalAmount.subtract(vat);
                    if (net.signum() > 0)
                        lines.add(line(mapping.salesReturnsAccount(), net, BigDecimal.ZERO,
                                "Giảm trừ doanh thu hàng bán trả lại"));
                    if (vat.signum() > 0)
                        lines.add(line(mapping.vatOutputAccount(), vat, BigDecimal.ZERO,
                                "Điều chỉnh VAT đầu ra hàng trả lại"));
                    lines.add(line(mapping.refundClearingAccount(), BigDecimal.ZERO, totalAmount,
                            "Phải trả hoàn tiền khách hàng"));
                    // Hoàn COGS chỉ phần RESTOCK đã nhận (snapshot cogsAmount = cogsReversal).
                    if (cogsAmount != null && cogsAmount.signum() > 0) {
                        lines.add(line(mapping.inventoryAccount(), cogsAmount, BigDecimal.ZERO,
                                "Nhập lại kho hàng trả lại RESTOCK"));
                        lines.add(
                                line(mapping.cogsAccount(), BigDecimal.ZERO, cogsAmount, "Hoàn giá vốn hàng trả lại"));
                    }
                } else if ("RETURN_COGS_REVERSAL".equals(settlement)) {
                    lines.add(line(mapping.inventoryAccount(), totalAmount, BigDecimal.ZERO,
                            "Nhập lại kho hàng trả lại RESTOCK"));
                    lines.add(line(mapping.cogsAccount(), BigDecimal.ZERO, totalAmount, "Hoàn giá vốn hàng trả lại"));
                } else if ("RETURN_DEBT_SETTLEMENT".equals(settlement)) {
                    lines.add(line(mapping.refundClearingAccount(), totalAmount, BigDecimal.ZERO,
                            "Quyết toán phải trả hoàn tiền"));
                    lines.add(line(mapping.receivableAccount(), BigDecimal.ZERO, totalAmount,
                            "Giảm phải thu khách hàng do trả hàng ghi nợ"));
                } else {
                    lines.add(line(mapping.refundClearingAccount(), totalAmount, BigDecimal.ZERO,
                            "Quyết toán phải trả hoàn tiền"));
                    lines.add(line(mapping.settlementAccount(cashPayment), BigDecimal.ZERO, totalAmount,
                            "Chi hoàn tiền khách hàng"));
                }
            } else if (!"REPAYMENT".equals(settlement)
                    && !settlement.startsWith("RETURN_")
                    && cogsAmount != null
                    && cogsAmount.signum() > 0) {
                // Khách trả nợ: tiền vào thật, giảm phải thu 131; doanh thu
                // đã ghi nhận lúc bán ghi nợ nên không ghi lại.
                lines.add(line(mapping.settlementAccount(cashPayment), totalAmount, BigDecimal.ZERO,
                        "Thu tiền khách trả nợ"));
                lines.add(line(mapping.receivableAccount(), BigDecimal.ZERO, totalAmount, "Giảm phải thu khách hàng"));
            } else {
                // PAID: Nợ 1111/1121. RECEIVABLE (bán ghi nợ): Nợ 131.
                boolean receivable = "RECEIVABLE".equals(settlement);
                lines.add(line(receivable ? mapping.receivableAccount()
                        : mapping.settlementAccount(cashPayment),
                        totalAmount, BigDecimal.ZERO,
                        receivable ? "Phải thu khách hàng bán ghi nợ" : "Thu tiền bán hàng"));
                lines.add(line(mapping.revenueAccount(), BigDecimal.ZERO, revenue, "Doanh thu bán lẻ hàng hóa"));
                if (vat.signum() > 0)
                    lines.add(line(mapping.vatOutputAccount(), BigDecimal.ZERO, vat, "Thuế GTGT đầu ra phải nộp"));
            }
            // Giá vốn chỉ ghi khi có snapshot COGS dương; null là chưa đủ bằng chứng, không
            // bịa 0.
            if (!"REPAYMENT".equals(settlement)
                    && !settlement.startsWith("RETURN_")
                    && cogsAmount != null
                    && cogsAmount.signum() > 0) {
                lines.add(line(mapping.cogsAccount(), cogsAmount, BigDecimal.ZERO, "Giá vốn hàng bán"));
                lines.add(line(mapping.inventoryAccount(), BigDecimal.ZERO, cogsAmount, "Xuất kho hàng bán"));
            }
            var journal = postingService.postJournal(CreateJournalEntryCommand.builder()
                    .merchantId(merchantId).storeId(storeId)
                    .postingDate(recognition).entryDate(recognition)
                    .businessPostingKey(eventKey)
                    .sourceModule("REPAYMENT".equals(settlementType) ? "FINANCE" : "ORDER")
                    .sourceDocumentType("REPAYMENT".equals(settlementType) ? "CUSTOMER_DEBT"
                            : settlementType != null && settlementType.startsWith("RETURN_") ? "SALES_RETURN" : "ORDER")
                    .sourceDocumentId(orderId)
                    .description("REPAYMENT".equals(settlementType) ? "Ghi sổ khách trả nợ " + orderId
                            : settlementType != null && settlementType.startsWith("RETURN_")
                                    ? "Ghi sổ trả hàng " + orderId
                                    : "Ghi sổ bán hàng đơn " + orderId)
                    .actorId(actorId == null ? "SYSTEM" : actorId)
                    .lines(lines).build());
            markPosted(eventKey, journal.getId());
        } catch (DuplicateBusinessPostingException e) {
            // Đã ghi sổ trước đó: tra bút toán thật để đóng nghĩa vụ POSTED.
            var existing = postingService.getJournalEntryByBusinessKey(merchantId, eventKey);
            if (existing.isPresent()) {
                markPosted(eventKey, existing.get().getId());
            } else {
                // Trùng key mà không tra được bút toán: ghi FAILED kèm lý do
                // để đối soát, không để PENDING trống failure_reason.
                markFailed(eventKey, "Trùng businessPostingKey nhưng không tìm thấy bút toán: " + eventKey);
            }
        } catch (Exception e) {
            // Nghĩa vụ FAILED bền vững để đối soát/retry; không chặn thanh toán
            // đã commit nghĩa vụ PENDING, nhưng cũng không chỉ log.
            log.warn("Ghi sổ thất bại orderId={} merchantId={}: {}", orderId, merchantId, e.getMessage());
            markFailed(eventKey, e.getMessage());
        }
    }

    /** ACCOUNTING hiệu lực theo Merchant (cô lập từng Merchant, DEC-GRAD-09). */
    private boolean accountingEffective(String merchantId, String storeId) {
        return organizationBranchApi.findActiveMerchantBranch(merchantId)
                .map(branch -> groupCapabilityApi.state(branch.groupId(), merchantId, storeId,
                        GroupCapabilityApi.Capability.ACCOUNTING).effective())
                .orElse(false);
    }

    // Snapshot số tiền/phương thức thu tại thời điểm phát sinh nghĩa vụ:
    // retry dựng lại giao dịch gốc từ snapshot bất biến này, không đọc lại
    // Order hiện tại (đơn có thể đã bị trả hàng/điều chỉnh sau đó).
    // ON CONFLICT DO NOTHING giữ snapshot đầu tiên, không ghi đè lịch sử.
    private void insertPendingObligation(String merchantId, String storeId, String orderId,
            String eventKey, LocalDate recognition,
            BigDecimal totalAmount, BigDecimal vatAmount,
            boolean cashPayment, String actorId, String policyVersion, BigDecimal cogsAmount,
            String settlementType, String customerId) {
        jdbcTemplate.update("""
                INSERT INTO accounting_schema.posting_obligations
                    (merchant_id, store_id, source_type, source_id, event_key, status,
                     recognition_date, total_amount, vat_amount, cash_payment, actor_id, policy_version, cogs_amount,
                     settlement_type, customer_id)
                VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (event_key) DO NOTHING
                """, merchantId, storeId,
                "REPAYMENT".equals(settlementType) ? "CUSTOMER_DEBT"
                        : settlementType != null && settlementType.startsWith("RETURN_") ? "SALES_RETURN" : "ORDER",
                orderId, eventKey, recognition,
                totalAmount, vatAmount, cashPayment, actorId, policyVersion, cogsAmount,
                settlementType, customerId);
    }

    /** Cập nhật ở transaction riêng; không hạ POSTED, POSTED phải có journal. */
    private void markPosted(String eventKey, UUID journalId) {
        // Giữ failure_reason lịch sử (lỗi/retry trước đó) để đối soát, không xóa.
        requiresNew().executeWithoutResult(tx -> jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET status = 'POSTED', journal_id = ?, updated_at = now()
                WHERE event_key = ? AND status <> 'POSTED'
                """, journalId, eventKey));
    }

    private void markFailed(String eventKey, String reason) {
        // Không tăng retry_count ở đây: lần ghi sổ đầu thất bại không phải
        // retry, và retry đã đếm một lần ở retryObligation. Lý do mới nối
        // vào lịch sử thay vì ghi đè lý do gốc.
        requiresNew().executeWithoutResult(tx -> jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET status = 'FAILED',
                    failure_reason = CASE
                        WHEN failure_reason IS NULL OR failure_reason = '' THEN ?
                        ELSE failure_reason || ' | ' || ? END,
                    updated_at = now()
                WHERE event_key = ? AND status <> 'POSTED'
                """, reason, reason, eventKey));
    }

    private TransactionTemplate requiresNew() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private CreateJournalLineCommand line(String code, BigDecimal debit, BigDecimal credit, String desc) {
        return CreateJournalLineCommand.builder().accountCode(code)
                .debitAmount(debit).creditAmount(credit).description(desc).build();
    }
}
