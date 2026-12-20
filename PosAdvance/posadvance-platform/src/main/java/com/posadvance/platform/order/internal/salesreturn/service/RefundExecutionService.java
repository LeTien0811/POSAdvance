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

    // 6A-5b: setter injection de khong doi constructor hien huu.
    private com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations;
    private com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocations;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void refundAllocationContract(
            com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations,
            com.posadvance.platform.order.internal.salesreturn.repository.ReturnRefundAllocationRepository refundAllocations) {
        this.paymentAllocations = paymentAllocations;
        this.refundAllocations = refundAllocations;
    }

    private ReturnCase locked(UUID id, String permission) {
        access.actor();
        ReturnCase c = cases.findByIdWithLock(id).orElseThrow(ReturnAccessPolicy::denied);
        access.require(c.getMerchantId(), c.getStoreId(), id.toString(), permission);
        return c;
    }
    @Transactional
    public ReturnCaseResponse approveRefund(UUID id, ApproveRefundRequest request) {
        access.actor();
        var scope = cases.findDisbursementScope(id).orElseThrow(ReturnAccessPolicy::denied);
        access.require(scope.getMerchantId(), scope.getStoreId(), id.toString(),
                FinancePermissions.REFUND_APPROVAL);
        // Khoa Order truoc ReturnCase (cung thu tu voi disburse) de ke hoach
        // phan bo hoan cua cac case cung don khong vuot tran phan thanh toan goc.
        var lockedOrder = orders.findByIdWithLock(scope.getOrderId())
                .orElseThrow(ReturnAccessPolicy::denied);
        ReturnCase c = locked(id, FinancePermissions.REFUND_APPROVAL);
        if (!lockedOrder.getId().equals(c.getOrderId())) throw ReturnAccessPolicy.denied();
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
            // 6A-5b: lap ke hoach phan bo theo tung phan thanh toan goc va
            // dieu chinh no truoc phan tien (BCR-03), ke ca don ket hop
            // tien mat/chuyen khoan + no.
            var order = orders.findById(saved.getOrderId()).orElseThrow(ReturnAccessPolicy::denied);
            planRefundAllocations(saved, order, amount);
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
        // 6A-5b: case co dong phan bo hoan thi quyet toan theo tung phan goc;
        // case cu chua co dong phan bo giu nguyen duong mot kenh ben duoi.
        if (refundAllocations != null) {
            var rows = refundAllocations.findByReturnCaseIdOrderBySequenceNoAsc(id);
            if (!rows.isEmpty()) return disburseAllocated(c, order, request, rows);
        }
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


    /**
     * 6A-5b: lap + luu ke hoach phan bo hoan khi duyet, dieu chinh phan no
     * ngay (truoc phan tien). Phan no da duoc khach tra truoc do (dieu chinh
     * thuc te nho hon ke hoach) chuyen thanh dong hoan tien mat rieng.
     */
    private void planRefundAllocations(ReturnCase saved,
            com.posadvance.platform.order.internal.entity.Order order, BigDecimal amount) {
        if (paymentAllocations == null || refundAllocations == null)
            throw SalesReturnService.conflict("RETURN_REFUND_ALLOCATION_UNAVAILABLE");
        var prior = refundAllocations.findPriorByOrderId(order.getId(), saved.getId());
        var priorByAllocation = new java.util.HashMap<UUID, BigDecimal>();
        var priorByMethod = new java.util.HashMap<String, BigDecimal>();
        for (var row : prior) {
            if (row.getOrderPaymentAllocationId() != null)
                priorByAllocation.merge(row.getOrderPaymentAllocationId(), row.getAmount(), BigDecimal::add);
            priorByMethod.merge(row.getOriginalMethod(), row.getAmount(), BigDecimal::add);
        }
        var originals = new java.util.ArrayList<RefundAllocationPlanner.Original>();
        var payments = paymentAllocations.findByOrderIdOrderBySequenceNoAsc(order.getId());
        if (!payments.isEmpty()) {
            for (var pay : payments) {
                if (!java.util.Objects.equals(pay.getMerchantId(), saved.getMerchantId())
                        || !java.util.Objects.equals(pay.getStoreId(), saved.getStoreId()))
                    throw ReturnAccessPolicy.denied();
                originals.add(new RefundAllocationPlanner.Original(pay.getId(), pay.getSequenceNo(),
                        pay.getPaymentMethod().name(), pay.getAmount(),
                        priorByAllocation.getOrDefault(pay.getId(), BigDecimal.ZERO)));
            }
        } else {
            // Don cu mot phuong thuc lich su, khong co dong phan bo thanh toan.
            if (order.getPaymentMethod() == null || order.getTotalAmount() == null)
                throw SalesReturnService.conflict("REFUND_ORIGINAL_PAYMENT_MISSING");
            String method = order.getPaymentMethod().name();
            originals.add(new RefundAllocationPlanner.Original(null, 1, method,
                    order.getTotalAmount(), priorByMethod.getOrDefault(method, BigDecimal.ZERO)));
        }
        var planned = RefundAllocationPlanner.plan(amount, originals);
        var rows = new java.util.ArrayList<com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation>();
        for (var plan : planned) {
            rows.add(refundAllocations.save(com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation.builder()
                    .returnCaseId(saved.getId())
                    .orderPaymentAllocationId(plan.allocationId())
                    .sequenceNo(plan.sequenceNo())
                    .originalMethod(plan.originalMethod())
                    .refundMethod(plan.refundMethod())
                    .amount(plan.amount())
                    .status("PENDING")
                    .build()));
        }
        BigDecimal plannedDebt = rows.stream()
                .filter(r -> "DEBT_ADJUSTMENT".equals(r.getRefundMethod()))
                .map(r -> r.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (plannedDebt.signum() == 0) return;
        var debt = customerDebt.getIfAvailable();
        if (debt == null || order.getCustomerId() == null)
            throw SalesReturnService.conflict("RETURN_DEBT_ADJUSTMENT_UNAVAILABLE");
        var adj = debt.adjustForReturn(UUID.fromString(saved.getMerchantId()),
                UUID.fromString(access.actor().membershipId()),
                UUID.fromString(order.getCustomerId()), saved.getOrderId(), saved.getId(), plannedDebt);
        BigDecimal adjusted = adj.allocations().stream()
                .map(a -> a.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (adjusted.signum() < 0 || adjusted.compareTo(plannedDebt) > 0)
            throw SalesReturnService.conflict("RETURN_DEBT_ADJUSTMENT_EVIDENCE_INVALID");
        int nextSeq = rows.stream().mapToInt(r -> r.getSequenceNo()).max().orElse(0) + 1;
        BigDecimal excess = plannedDebt.subtract(adjusted);
        for (var row : rows) {
            if (!"DEBT_ADJUSTMENT".equals(row.getRefundMethod())) continue;
            // Chia so dieu chinh thuc te theo thu tu dong no; phan vuot con no
            // cua dong cuoi chuyen thanh hoan tien mat.
            BigDecimal take = adjusted.min(row.getAmount());
            BigDecimal rowExcess = row.getAmount().subtract(take);
            row.setAmount(take);
            row.setStatus("SETTLED");
            row.setSettledBy(access.actor().membershipId());
            row.setSettledAt(LocalDateTime.now());
            refundAllocations.save(row);
            adjusted = adjusted.subtract(take);
            if (rowExcess.signum() > 0) {
                refundAllocations.save(com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation.builder()
                        .returnCaseId(saved.getId())
                        .orderPaymentAllocationId(row.getOrderPaymentAllocationId())
                        .sequenceNo(nextSeq++)
                        .originalMethod(row.getOriginalMethod())
                        .refundMethod("CASH")
                        .amount(rowExcess)
                        .status("PENDING")
                        .build());
            }
        }
        BigDecimal debtAdjusted = plannedDebt.subtract(excess);
        if (debtAdjusted.signum() > 0) {
            saved.setDebtAdjustedAmount(debtAdjusted);
            cases.save(saved);
            var posting = salesPosting.getIfAvailable();
            if (posting == null) throw SalesReturnService.conflict("RETURN_POSTING_UNAVAILABLE");
            posting.postSalesReturnDebtSettlement(saved.getMerchantId(), saved.getStoreId(),
                    saved.getId().toString(), debtAdjusted, access.actor().membershipId(),
                    java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        }
    }

    /**
     * 6A-5b: quyet toan tung dong phan bo. Cac dong cung kenh duoc gom thanh
     * mot lan chi/ghi nhan theo case de giu idempotency Finance hien huu;
     * bang chung ghi lai tren tung dong.
     */
    private ReturnCaseResponse disburseAllocated(ReturnCase c,
            com.posadvance.platform.order.internal.entity.Order order,
            DisburseRefundRequest request,
            java.util.List<com.posadvance.platform.order.internal.salesreturn.entity.ReturnRefundAllocation> rows) {
        var approved = c.getApprovedRefundAmount();
        if (approved == null || approved.signum() <= 0)
            throw SalesReturnService.bad("ONE_FULL_APPROVED_REFUND_REQUIRED");
        var instructions = new java.util.HashMap<Integer, DisburseRefundRequest.AllocationInstruction>();
        if (request != null && request.getAllocations() != null) {
            for (var ins : request.getAllocations()) {
                if (ins == null || ins.getSequenceNo() == null
                        || instructions.put(ins.getSequenceNo(), ins) != null)
                    throw SalesReturnService.bad("REFUND_ALLOCATION_INSTRUCTION_INVALID");
            }
        }
        var knownSeq = rows.stream().map(r -> r.getSequenceNo()).collect(java.util.stream.Collectors.toSet());
        if (!knownSeq.containsAll(instructions.keySet()))
            throw SalesReturnService.bad("REFUND_ALLOCATION_INSTRUCTION_INVALID");

        boolean anyCashSettled = rows.stream().anyMatch(r -> "CASH".equals(r.getRefundMethod())
                && "SETTLED".equals(r.getStatus()));
        for (var row : rows) {
            var ins = instructions.get(row.getSequenceNo());
            if (ins == null || ins.getRefundMethod() == null || ins.getRefundMethod().isBlank()) continue;
            String desired = ins.getRefundMethod().trim().toUpperCase(java.util.Locale.ROOT);
            if (desired.equals(row.getRefundMethod())) continue;
            if ("SETTLED".equals(row.getStatus()))
                throw SalesReturnService.conflict("REFUND_REPLAY_CONFLICT");
            // Chi cho quan ly doi chuyen khoan goc sang tien mat, kem ly do + chung cu.
            if (!"MANUAL_BANK_TRANSFER".equals(row.getRefundMethod()) || !"CASH".equals(desired))
                throw SalesReturnService.bad("REFUND_METHOD_SWITCH_NOT_SUPPORTED");
            if (ins.getSwitchReason() == null || ins.getSwitchReason().isBlank()
                    || ins.getSwitchEvidenceReference() == null || ins.getSwitchEvidenceReference().isBlank())
                throw SalesReturnService.bad("REFUND_METHOD_SWITCH_EVIDENCE_REQUIRED");
            if (anyCashSettled)
                throw SalesReturnService.conflict("REFUND_METHOD_SWITCH_AFTER_CASH_SETTLED");
            access.require(c.getMerchantId(), c.getStoreId(), c.getId().toString(),
                    FinancePermissions.REFUND_APPROVAL);
            row.setRefundMethod("CASH");
            row.setSwitchReason(ins.getSwitchReason().trim());
            row.setSwitchEvidenceReference(ins.getSwitchEvidenceReference().trim());
            refundAllocations.save(row);
        }

        BigDecimal cashTotal = rows.stream().filter(r -> "CASH".equals(r.getRefundMethod()))
                .map(r -> r.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal transferTotal = rows.stream().filter(r -> "MANUAL_BANK_TRANSFER".equals(r.getRefundMethod()))
                .map(r -> r.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal debtAdjusted = c.getDebtAdjustedAmount() == null ? BigDecimal.ZERO : c.getDebtAdjustedAmount();
        if (cashTotal.add(transferTotal).add(debtAdjusted).compareTo(approved) != 0)
            throw SalesReturnService.conflict("REFUND_ALLOCATION_TOTAL_MISMATCH");
        if (request != null && request.getAmount() != null
                && request.getAmount().compareTo(cashTotal.add(transferTotal)) != 0)
            throw SalesReturnService.bad("ONE_FULL_APPROVED_REFUND_REQUIRED");

        if (c.getRefundStatus() == RefundStatus.REFUNDED) {
            // Replay: chi chap nhan khi moi dong da quyet toan dung ke hoach.
            if (rows.stream().anyMatch(r -> !"SETTLED".equals(r.getStatus())))
                throw SalesReturnService.conflict("REFUND_REPLAY_CONFLICT");
            return returns.mapToResponse(c);
        }

        // Bang chung chuyen khoan: mot quy + mot ma giao dich cho ca case.
        UUID moneyAccountId = null;
        String externalReference = null;
        for (var row : rows) {
            if (!"MANUAL_BANK_TRANSFER".equals(row.getRefundMethod())) continue;
            var ins = instructions.get(row.getSequenceNo());
            UUID account = ins != null && ins.getMoneyAccountId() != null ? ins.getMoneyAccountId()
                    : request == null ? null : request.getMoneyAccountId();
            String reference = ins != null && ins.getExternalReference() != null
                    && !ins.getExternalReference().isBlank() ? ins.getExternalReference().trim()
                    : request == null || request.getExternalReference() == null ? null
                    : request.getExternalReference().trim();
            if ("SETTLED".equals(row.getStatus())) {
                account = row.getMoneyAccountId();
                reference = row.getExternalReference();
            }
            if (account == null || reference == null || reference.isBlank())
                throw SalesReturnService.bad("MANUAL_BANK_REFUND_EVIDENCE_REQUIRED");
            if (moneyAccountId != null && (!moneyAccountId.equals(account)
                    || !externalReference.equals(reference)))
                throw SalesReturnService.bad("REFUND_TRANSFER_EVIDENCE_CONFLICT");
            moneyAccountId = account;
            externalReference = reference;
        }

        // Tien mat truoc: thieu tien trong ca thi chua quyet toan chuyen khoan.
        UUID cashTransactionId = null;
        UUID cashShiftId = null;
        String cashActor = null;
        java.time.Instant cashConfirmedAt = null;
        boolean cashPending = rows.stream().anyMatch(r -> "CASH".equals(r.getRefundMethod())
                && !"SETTLED".equals(r.getStatus()));
        if (cashTotal.signum() > 0 && cashPending) {
            var result = cashRefunds.disburse(new com.posadvance.platform.finance.api.CashRefundApi.Command(
                    c.getId(), c.getOrderId().toString(), c.getMerchantId(), c.getStoreId(), cashTotal));
            if (result == null) throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
            if ("INSUFFICIENT_FUNDS".equals(result.outcome())) {
                for (var row : rows) {
                    if ("CASH".equals(row.getRefundMethod()) && !"SETTLED".equals(row.getStatus())) {
                        row.setStatus("PENDING_DISBURSEMENT");
                        refundAllocations.save(row);
                    }
                }
                c.setRefundStatus(RefundStatus.PENDING_DISBURSEMENT);
                c.setDisbursementBlockReason("INSUFFICIENT_EVIDENCED_CASH");
                return returns.mapToResponse(cases.save(c));
            }
            if (!"DISBURSED".equals(result.outcome()) || result.refundTransactionId() == null
                    || result.shiftId() == null || result.confirmedAt() == null
                    || result.performedByMembershipId() == null || result.amount() == null
                    || result.amount().compareTo(cashTotal) != 0)
                throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
            cashTransactionId = result.refundTransactionId();
            cashShiftId = result.shiftId();
            cashActor = result.performedByMembershipId();
            cashConfirmedAt = result.confirmedAt();
            for (var row : rows) {
                if (!"CASH".equals(row.getRefundMethod()) || "SETTLED".equals(row.getStatus())) continue;
                row.setStatus("SETTLED");
                row.setRefundTransactionId(cashTransactionId);
                row.setShiftId(cashShiftId);
                row.setSettledBy(cashActor);
                row.setSettledAt(LocalDateTime.ofInstant(cashConfirmedAt, java.time.ZoneOffset.UTC));
                refundAllocations.save(row);
            }
        } else if (cashTotal.signum() > 0) {
            var settledCash = rows.stream().filter(r -> "CASH".equals(r.getRefundMethod())).findFirst().orElseThrow();
            cashTransactionId = settledCash.getRefundTransactionId();
            cashShiftId = settledCash.getShiftId();
            cashActor = settledCash.getSettledBy();
        }

        java.time.Instant transferConfirmedAt = null;
        boolean transferPending = rows.stream().anyMatch(r -> "MANUAL_BANK_TRANSFER".equals(r.getRefundMethod())
                && !"SETTLED".equals(r.getStatus()));
        if (transferTotal.signum() > 0 && transferPending) {
            var manual = manualBankRefunds.getIfAvailable();
            if (manual == null) throw SalesReturnService.conflict("MANUAL_BANK_REFUND_UNAVAILABLE");
            var settled = manual.settle(new com.posadvance.platform.finance.api.ManualBankRefundApi.Command(
                    c.getId(), c.getOrderId().toString(), c.getMerchantId(), c.getStoreId(),
                    moneyAccountId, transferTotal, externalReference, access.actor().membershipId()));
            if (settled == null || !"SETTLED".equals(settled.outcome())
                    || settled.amount() == null || settled.amount().compareTo(transferTotal) != 0)
                throw SalesReturnService.conflict("REFUND_FINANCE_EVIDENCE_MISSING");
            transferConfirmedAt = settled.confirmedAt();
            for (var row : rows) {
                if (!"MANUAL_BANK_TRANSFER".equals(row.getRefundMethod())
                        || "SETTLED".equals(row.getStatus())) continue;
                row.setStatus("SETTLED");
                row.setMoneyAccountId(settled.moneyAccountId());
                row.setExternalReference(settled.externalReference());
                row.setSettledBy(access.actor().membershipId());
                row.setSettledAt(LocalDateTime.ofInstant(transferConfirmedAt, java.time.ZoneOffset.UTC));
                refundAllocations.save(row);
            }
        }

        c.setActualRefundedAmount(approved);
        c.setRefundMethod(cashTotal.signum() > 0 && transferTotal.signum() > 0 ? "SPLIT"
                : cashTotal.signum() > 0 ? "CASH"
                : transferTotal.signum() > 0 ? "MANUAL_BANK_TRANSFER" : "DEBT_ADJUSTMENT");
        c.setRefundTransactionId(cashTransactionId);
        c.setRefundShiftId(cashShiftId);
        c.setRefundMoneyAccountId(moneyAccountId);
        c.setRefundExternalReference(externalReference);
        c.setDisbursedBy(cashActor != null ? cashActor : access.actor().membershipId());
        c.setDisbursedAt(LocalDateTime.now());
        c.setDisbursementBlockReason(null);
        c.setRefundStatus(RefundStatus.REFUNDED);
        ReturnWorkflow.refresh(c);
        ReturnCase saved = cases.save(c);
        if (cashTotal.signum() > 0 || transferTotal.signum() > 0) {
            var posting = salesPosting.getIfAvailable();
            if (posting == null) throw SalesReturnService.conflict("RETURN_POSTING_UNAVAILABLE");
            posting.postSalesReturnSettlementSplit(saved.getMerchantId(), saved.getStoreId(),
                    saved.getId().toString(), cashTotal, transferTotal,
                    saved.getDisbursedBy(), java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")));
        }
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
