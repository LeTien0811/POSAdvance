package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.finance.api.FinancePermissions;

import com.posadvance.platform.order.internal.salesreturn.dto.request.*;
import com.posadvance.platform.order.internal.salesreturn.dto.response.ReturnCaseResponse;
import com.posadvance.platform.order.internal.salesreturn.entity.ReturnCase;
import com.posadvance.platform.order.internal.salesreturn.enums.RefundStatus;
import com.posadvance.platform.order.internal.salesreturn.repository.ReturnCaseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefundExecutionService {
    private final ReturnCaseRepository cases;
    private final ReturnAccessPolicy access;
    private final SalesReturnService returns;
    private final com.posadvance.platform.finance.api.CashRefundApi cashRefunds;
    private final com.posadvance.platform.order.internal.repository.OrderRepository orders;
    private final com.posadvance.platform.order.internal.repository.OrderItemRepository orderItems;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.accounting.api.SalesPostingApi> salesPosting;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.finance.api.CustomerDebtApi> customerDebt;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.finance.api.ManualBankRefundApi> manualBankRefunds;

    private ReturnCase locked(UUID id, String permission) {
        access.actor();
        ReturnCase c = cases.findByIdWithLock(id).orElseThrow(ReturnAccessPolicy::denied);
        access.require(c.getMerchantId(), c.getStoreId(), id.toString(), permission);
        return c;
    }
    @Transactional
    public ReturnCaseResponse approveRefund(UUID id, ApproveRefundRequest request) {
        ReturnCase c = locked(id, FinancePermissions.REFUND_APPROVAL);
        if (!c.isRefundRequested()) throw SalesReturnService.bad("REFUND_NOT_REQUESTED");
        if (c.getRefundStatus() != RefundStatus.PENDING_APPROVAL || ReturnWorkflow.frozen(c)) throw SalesReturnService.conflict("REFUND_DECISION_ALREADY_RECORDED");
        BigDecimal amount = request == null || request.getApprovedRefundAmount() == null ? c.getRequestedAmount() : request.getApprovedRefundAmount();
        if (amount.signum() < 0 || amount.scale()>4 || amount.precision()>19 || amount.precision()-(long)amount.scale()>15 || amount.compareTo(c.getRequestedAmount()) > 0) throw SalesReturnService.bad("REFUND_AMOUNT_EXCEEDS_REQUEST");
        c.setApprovalNotes(request == null ? null : request.getNotes());
        c.setApprovedRefundAmount(amount);
        c.setApprovedBy(access.actor().membershipId()); c.setApprovedAt(LocalDateTime.now());
        c.setRefundStatus(RefundStatus.APPROVED);
        ReturnWorkflow.refresh(c);
        ReturnCase saved = cases.save(c);
        // BCR-03 ghi nhận giảm trừ/VAT/clearing khi duyệt (nghĩa vụ bền vững
        // cùng transaction; ghi sổ sau commit từ snapshot). Thiếu bean kế toán
        // thì fail-closed, không duyệt mà mất nghĩa vụ.
        if (amount.signum() > 0) {
            var posting = salesPosting.getIfAvailable();
            if (posting == null) throw SalesReturnService.conflict("RETURN_POSTING_UNAVAILABLE");
            var originals = orderItems.findByOrderId(saved.getOrderId());
            var calc = calculateReturnPosting(saved, amount, originals);
            // BCR-03 VAT lũy kế: tổng điều chỉnh mọi case cùng đơn không vượt
            // VAT snapshot gốc; phần dư do làm tròn bị chặn ở mức còn lại.
            BigDecimal originalVat = originals.stream()
                    .map(o -> o.getVatAmount() == null ? BigDecimal.ZERO : o.getVatAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal priorVat = cases.findByOrderId(saved.getOrderId()).stream()
                    .filter(o -> !o.getId().equals(saved.getId()))
                    .map(o -> o.getApprovedVatAmount() == null ? BigDecimal.ZERO : o.getApprovedVatAmount())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal vat = calc.vatAmount().min(originalVat.subtract(priorVat).max(BigDecimal.ZERO));
            saved.setApprovedVatAmount(vat);
            cases.save(saved);
            // COGS hoàn theo sự kiện thực nhận RESTOCK (inspect), không ghi tại duyệt.
            posting.postSalesReturnRecognition(saved.getMerchantId(), saved.getStoreId(),
                    saved.getId().toString(), saved.getOrderId().toString(), amount,
                    vat, BigDecimal.ZERO, access.actor().membershipId(),
                    java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
            // BCR-03 đơn ghi nợ: quyết toán trước bằng giảm phải thu; phần vượt
            // phần còn nợ (đã trả một phần) mới chi tiền mặt ở bước disburse.
            var order = orders.findById(saved.getOrderId()).orElseThrow(ReturnAccessPolicy::denied);
            if (order.getPaymentMethod() != null && "DEBT".equals(order.getPaymentMethod().name())) {
                var debt = customerDebt.getIfAvailable();
                if (debt == null || order.getCustomerId() == null)
                    throw SalesReturnService.conflict("RETURN_DEBT_ADJUSTMENT_UNAVAILABLE");
                var adj = debt.adjustForReturn(UUID.fromString(saved.getMerchantId()),
                        UUID.fromString(access.actor().membershipId()),
                        UUID.fromString(order.getCustomerId()), saved.getOrderId(), saved.getId(), amount);
                BigDecimal adjusted = adj.allocations().stream()
                        .map(a -> a.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
                if (adjusted.signum() > 0) {
                    saved.setDebtAdjustedAmount(adjusted);
                    cases.save(saved);
                    posting.postSalesReturnDebtSettlement(saved.getMerchantId(), saved.getStoreId(),
                            saved.getId().toString(), adjusted, access.actor().membershipId(),
                            java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
                }
            }
        }
        return returns.mapToResponse(saved);
    }
    @Transactional
    public ReturnCaseResponse rejectRefund(UUID id, RejectRefundRequest request) {
        ReturnCase c = locked(id, FinancePermissions.REFUND_APPROVAL);
        if (!c.isRefundRequested() || request == null || request.getRejectionReason() == null || request.getRejectionReason().isBlank()) throw SalesReturnService.bad("REFUND_REJECTION_REASON_REQUIRED");
        if (c.getRefundStatus() != RefundStatus.PENDING_APPROVAL || ReturnWorkflow.frozen(c)) throw SalesReturnService.conflict("REFUND_DECISION_ALREADY_RECORDED");
        c.setRejectedBy(access.actor().membershipId()); c.setRejectedAt(LocalDateTime.now()); c.setRejectionReason(request.getRejectionReason());
        c.setRefundStatus(RefundStatus.REJECTED);
        // Rejection of money does not discard received goods or release return quantity eligibility.
        ReturnWorkflow.refresh(c);
        return returns.mapToResponse(cases.save(c));
    }
    @Transactional
    public ReturnCaseResponse disburseCashRefund(UUID id, DisburseRefundRequest request) {
        access.actor();
        // Read target only to determine lock order, authorize before acquiring any target lock.
        var target=cases.findDisbursementScope(id).orElseThrow(ReturnAccessPolicy::denied);
        access.require(target.getMerchantId(),target.getStoreId(),id.toString(),FinancePermissions.REFUND_DISBURSEMENT);
        var order=orders.findByIdWithLock(target.getOrderId()).orElseThrow(ReturnAccessPolicy::denied);
        ReturnCase c = locked(id, FinancePermissions.REFUND_DISBURSEMENT);
        if(!order.getId().equals(c.getOrderId()) || !java.util.Objects.equals(order.getMerchantId(),c.getMerchantId()) || !java.util.Objects.equals(order.getStoreId(),c.getStoreId())) throw ReturnAccessPolicy.denied();
        if (!java.util.Set.of(RefundStatus.APPROVED,RefundStatus.PENDING_DISBURSEMENT,RefundStatus.REFUNDED).contains(c.getRefundStatus())) throw SalesReturnService.conflict("REFUND_REQUIRES_APPROVAL");
        // CASH qua ca, hoặc MANUAL_BANK_TRANSFER ghi nhận chuyển khoản đã
        // thực hiện ngoài hệ thống kèm mã giao dịch. Không giả lập provider
        // refund bank/PayOS: không có lời gọi API nhà cung cấp nào.
        String method = request == null || request.getPaymentMethod() == null
                ? "CASH" : request.getPaymentMethod();
        if (!"CASH".equals(method) && !"MANUAL_BANK_TRANSFER".equals(method))
            throw SalesReturnService.bad("REFUND_METHOD_NOT_SUPPORTED");
        // ReturnCase ID is the stable payout idempotency key; partial installments are not supported.
        var approved=c.getApprovedRefundAmount();
        if(approved==null || approved.signum()<=0) throw SalesReturnService.bad("ONE_FULL_APPROVED_REFUND_REQUIRED");
        // Phần đã giảm nợ không chi tiền mặt nữa; chỉ chi phần còn lại.
        BigDecimal debtAdjusted = c.getDebtAdjustedAmount() == null ? BigDecimal.ZERO : c.getDebtAdjustedAmount();
        var amount = approved.subtract(debtAdjusted);
        if (amount.signum() == 0) {
            if (c.getRefundStatus() != RefundStatus.REFUNDED) {
                c.setActualRefundedAmount(approved);
                c.setDisbursedBy(access.actor().membershipId());
                c.setDisbursedAt(LocalDateTime.now());
                c.setRefundStatus(RefundStatus.REFUNDED);
                ReturnWorkflow.refresh(c);
                return returns.mapToResponse(cases.save(c));
            }
            return returns.mapToResponse(c);
        }
        if(amount.signum()<0 || request!=null && request.getAmount()!=null && amount.compareTo(request.getAmount())!=0) throw SalesReturnService.bad("ONE_FULL_APPROVED_REFUND_REQUIRED");
        if ("MANUAL_BANK_TRANSFER".equals(method)) {
            if (request.getMoneyAccountId() == null || request.getExternalReference() == null
                    || request.getExternalReference().isBlank())
                throw SalesReturnService.bad("MANUAL_BANK_REFUND_EVIDENCE_REQUIRED");
            String reference = request.getExternalReference().trim();
            if (c.getRefundStatus() == RefundStatus.REFUNDED) {
                // Replay chỉ hợp lệ khi đúng phương thức/quỹ/mã giao dịch đã ghi.
                if (!"MANUAL_BANK_TRANSFER".equals(c.getRefundMethod())
                        || !request.getMoneyAccountId().equals(c.getRefundMoneyAccountId())
                        || !reference.equals(c.getRefundExternalReference())
                        || c.getActualRefundedAmount().compareTo(approved) != 0)
                    throw SalesReturnService.conflict("REFUND_REPLAY_CONFLICT");
                return returns.mapToResponse(c);
            }
            var manual = manualBankRefunds.getIfAvailable();
            if (manual == null) throw SalesReturnService.conflict("MANUAL_BANK_REFUND_UNAVAILABLE");
            var settled = manual.settle(new com.posadvance.platform.finance.api.ManualBankRefundApi.Command(
                    id, c.getOrderId().toString(), c.getMerchantId(), c.getStoreId(),
                    request.getMoneyAccountId(), amount, reference,
                    access.actor().membershipId()));
            if (settled == null || !"SETTLED".equals(settled.outcome())
                    || settled.amount() == null || settled.amount().compareTo(amount) != 0)
                throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
            c.setActualRefundedAmount(amount.add(debtAdjusted));
            c.setRefundMethod("MANUAL_BANK_TRANSFER");
            c.setRefundMoneyAccountId(settled.moneyAccountId());
            c.setRefundExternalReference(settled.externalReference());
            c.setDisbursedBy(access.actor().membershipId());
            c.setDisbursedAt(LocalDateTime.ofInstant(settled.confirmedAt(), java.time.ZoneOffset.UTC));
            c.setDisbursementBlockReason(null); c.setRefundStatus(RefundStatus.REFUNDED);
            ReturnWorkflow.refresh(c);
            ReturnCase savedManual = cases.save(c);
            // Quyết toán clearing vào tài khoản ngân hàng (cashPayment=false).
            var postingManual = salesPosting.getIfAvailable();
            if (postingManual == null) throw SalesReturnService.conflict("RETURN_POSTING_UNAVAILABLE");
            postingManual.postSalesReturnSettlement(savedManual.getMerchantId(), savedManual.getStoreId(),
                    savedManual.getId().toString(), amount, false, access.actor().membershipId(),
                    java.time.LocalDate.ofInstant(settled.confirmedAt(), java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
            return returns.mapToResponse(savedManual);
        }
        var result=cashRefunds.disburse(new com.posadvance.platform.finance.api.CashRefundApi.Command(id,c.getOrderId().toString(),c.getMerchantId(),c.getStoreId(),amount));
        if(result==null) throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
        if("INSUFFICIENT_FUNDS".equals(result.outcome())) {
            if(c.getRefundStatus()==RefundStatus.REFUNDED) throw SalesReturnService.conflict("REFUND_REPLAY_EVIDENCE_MISSING");
            c.setRefundStatus(RefundStatus.PENDING_DISBURSEMENT);
            c.setDisbursementBlockReason("INSUFFICIENT_EVIDENCED_CASH");
            return returns.mapToResponse(cases.save(c));
        }
        if(!"DISBURSED".equals(result.outcome()) || result.refundTransactionId()==null || result.shiftId()==null || result.confirmedAt()==null || result.performedByMembershipId()==null || result.amount()==null || result.amount().compareTo(amount)!=0) throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
        if(c.getRefundStatus()==RefundStatus.REFUNDED) {
            if(!result.refundTransactionId().equals(c.getRefundTransactionId()) || !result.shiftId().equals(c.getRefundShiftId()) || c.getActualRefundedAmount().compareTo(approved)!=0) throw SalesReturnService.conflict("REFUND_REPLAY_CONFLICT");
            return returns.mapToResponse(c);
        }
        c.setActualRefundedAmount(result.amount().add(debtAdjusted));
        c.setRefundMethod("CASH");
        c.setRefundTransactionId(result.refundTransactionId()); c.setRefundShiftId(result.shiftId());
        c.setDisbursedBy(result.performedByMembershipId());
        c.setDisbursedAt(LocalDateTime.ofInstant(result.confirmedAt(),java.time.ZoneOffset.UTC));
        c.setDisbursementBlockReason(null); c.setRefundStatus(RefundStatus.REFUNDED);
        ReturnWorkflow.refresh(c);
        ReturnCase saved = cases.save(c);
        // BCR-03 quyết toán clearing chỉ khi chi thật đã có bằng chứng DISBURSED.
        var posting = salesPosting.getIfAvailable();
        if (posting == null) throw SalesReturnService.conflict("RETURN_POSTING_UNAVAILABLE");
        posting.postSalesReturnSettlement(saved.getMerchantId(), saved.getStoreId(),
                saved.getId().toString(), amount, true, result.performedByMembershipId(),
                java.time.LocalDate.ofInstant(result.confirmedAt(), java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        return returns.mapToResponse(saved);
    }

    public record ReturnPostingCalc(BigDecimal vatAmount, BigDecimal cogsReversal) {}

    /**
     * BCR-03: VAT theo snapshot từng dòng gốc (vatAmount x qty trả/qty gốc),
     * phân bổ số duyệt từng phần theo lineTotal từng dòng, dư làm tròn vào
     * dòng lớn nhất — không scale theo tổng đơn trộn thuế suất, không dùng
     * thuế suất hiện hành. COGS hoàn chỉ RESTOCK đã nhận thực tế.
     */
    static ReturnPostingCalc calculateReturnPosting(ReturnCase c, BigDecimal approved,
            java.util.List<com.posadvance.platform.order.internal.entity.OrderItem> originals) {
        var byId = new java.util.HashMap<java.util.UUID, com.posadvance.platform.order.internal.entity.OrderItem>();
        for (var o : originals) byId.put(o.getId(), o);
        var items = c.getItems() == null ? java.util.List.<com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem>of() : c.getItems();
        BigDecimal requested = items.stream().map(i -> i.getLineTotal() == null ? BigDecimal.ZERO : i.getLineTotal())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (requested.signum() <= 0) throw SalesReturnService.conflict("RETURN_LINE_EVIDENCE_MISSING");
        // Phân bổ approved theo dòng, residual vào dòng lineTotal lớn nhất.
        var allocated = new java.util.HashMap<java.util.UUID, BigDecimal>();
        BigDecimal sum = BigDecimal.ZERO;
        com.posadvance.platform.order.internal.salesreturn.entity.ReturnCaseItem largest = null;
        for (var i : items) {
            if (largest == null || i.getLineTotal().compareTo(largest.getLineTotal()) > 0) largest = i;
            BigDecimal a = approved.multiply(i.getLineTotal())
                    .divide(requested, 4, java.math.RoundingMode.HALF_UP);
            allocated.put(i.getId(), a); sum = sum.add(a);
        }
        if (largest != null) allocated.merge(largest.getId(), approved.subtract(sum), BigDecimal::add);
        BigDecimal vat = BigDecimal.ZERO, cogs = BigDecimal.ZERO;
        for (var i : items) {
            var o = byId.get(i.getOrderItemId());
            if (o == null || o.getQuantity() == null || o.getQuantity().signum() <= 0)
                throw SalesReturnService.conflict("RETURN_ORIGINAL_LINE_MISSING");
            if (o.getVatAmount() == null && o.getVatRate() != null && o.getVatRate().signum() > 0)
                throw SalesReturnService.conflict("RETURN_VAT_SNAPSHOT_MISSING");
            BigDecimal lineVatFull = o.getVatAmount() == null ? BigDecimal.ZERO
                    : o.getVatAmount().multiply(i.getRequestedQty())
                        .divide(o.getQuantity(), 4, java.math.RoundingMode.HALF_UP);
            if (i.getLineTotal().signum() > 0) {
                vat = vat.add(lineVatFull.multiply(allocated.get(i.getId()))
                        .divide(i.getLineTotal(), 4, java.math.RoundingMode.HALF_UP));
            }
            if (i.getDisposition() == com.posadvance.platform.order.internal.salesreturn.enums.ReturnDisposition.RESTOCK
                    && i.getReceivedQty() != null && i.getReceivedQty().signum() > 0
                    && i.getUnitCost() != null) {
                BigDecimal receivedBaseQty = i.getReceivedBaseQty() != null
                        ? i.getReceivedBaseQty() : i.getRequestedBaseQty();
                cogs = cogs.add((receivedBaseQty == null ? BigDecimal.ZERO : receivedBaseQty)
                        .multiply(i.getUnitCost())
                        .setScale(4, java.math.RoundingMode.HALF_UP));
            }
        }
        if (vat.compareTo(approved) > 0) vat = approved;
        return new ReturnPostingCalc(vat.setScale(4, java.math.RoundingMode.HALF_UP),
                cogs.setScale(4, java.math.RoundingMode.HALF_UP));
    }
}
