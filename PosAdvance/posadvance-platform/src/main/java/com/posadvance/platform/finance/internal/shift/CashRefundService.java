package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.finance.api.CashRefundApi;
import com.posadvance.platform.finance.api.query.*;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

/** Order -> approval -> Payment -> cashier guard. No network, no Order implementation import. */
@Service
@RequiredArgsConstructor
public class CashRefundService implements CashRefundApi {
    private final PaymentOrderLookup orders;
    private final CashRefundApprovalLookup approvals;
    private final CashShiftStore store;
    private final CashFundingService funds;
    private final CurrentActorContextProvider actors;

    // Lien ket quy that: setter optional nhu PaymentServiceImpl de khong pha
    // constructor fixture cu; thieu bean thi chi hoan fail-closed, khong ghi
    // DISBURSED khi so du quy chua giam.
    private com.posadvance.platform.finance.api.MoneyMovementApi moneyMovements;
    private com.posadvance.platform.finance.internal.money.MoneyMovementRepository movements;
    private com.posadvance.platform.finance.internal.money.MoneyAccountRepository moneyAccounts;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void moneyLinkage(com.posadvance.platform.finance.api.MoneyMovementApi movementsApi,
            com.posadvance.platform.finance.internal.money.MoneyMovementRepository movementsRepo,
            com.posadvance.platform.finance.internal.money.MoneyAccountRepository accountsRepo) {
        this.moneyMovements = movementsApi; this.movements = movementsRepo; this.moneyAccounts = accountsRepo;
    }
    private void requireMoneyLinkage() {
        if (moneyMovements == null || movements == null || moneyAccounts == null)
            throw CashShiftService.conflict("REFUND_FUND_LINKAGE_UNAVAILABLE");
    }
    private static String refundSourceKey(UUID returnCaseId) { return "POS_REFUND_CASH:" + returnCaseId; }

    // Replay chi hop le khi dong OUT da thuoc dung case nay; giao dich hoan
    // lich su co dong chi ca nhung thieu OUT phai doi soat rieng, khong ghi bu
    // khi nguoi dung bam lai.
    private void requirePriorOut(Command c, String currency) {
        requireMoneyLinkage();
        var out = movements.findByMerchantIdAndSourceKey(c.merchantId(), refundSourceKey(c.returnCaseId()))
                .orElseThrow(() -> CashShiftService.conflict("REFUND_FUND_RECONCILIATION_REQUIRED"));
        if (!"OUT".equals(out.getDirection()) || !"REFUND".equals(out.getSourceType())
                || !"CONFIRMED".equals(out.getStatus()) || out.getAmount() == null
                || out.getAmount().compareTo(c.amount()) != 0
                || !Objects.equals(currency, out.getCurrency())
                || !c.returnCaseId().toString().equals(out.getReference()))
            throw CashShiftService.conflict("REFUND_REPLAY_CONFLICT");
    }

    // Quy thuc chi la quy da nhan tien mat goc (dong IN theo phan bo/don),
    // khong chon dai quy mac dinh khi nhieu quy hoac thieu chung cu.
    private UUID resolveOriginalCashAccount(Command c, String currency,
            java.util.List<CashShiftStore.PaidCash> payments) {
        requireMoneyLinkage();
        if (payments.isEmpty()) throw CashShiftService.conflict("ORIGINAL_CASH_FUND_UNVERIFIED");
        UUID accountId = null;
        for (var payment : payments) {
            String key = payment.allocationId() != null
                    ? "POS_SALE_ALLOCATION:" + payment.allocationId() : "POS_SALE:" + c.orderId();
            var in = movements.findByMerchantIdAndSourceKey(c.merchantId(), key)
                    .orElseThrow(() -> CashShiftService.conflict("ORIGINAL_CASH_FUND_UNVERIFIED"));
            if (!"IN".equals(in.getDirection()) || !"CONFIRMED".equals(in.getStatus())
                    || in.getAmount() == null || payment.amount() == null
                    || in.getAmount().compareTo(payment.amount()) != 0
                    || !Objects.equals(currency, in.getCurrency())
                    || !c.orderId().equals(in.getReference()))
                throw CashShiftService.conflict("ORIGINAL_CASH_FUND_UNVERIFIED");
            if (accountId == null) accountId = in.getAccountId();
            else if (!accountId.equals(in.getAccountId()))
                throw CashShiftService.conflict("ORIGINAL_CASH_FUND_AMBIGUOUS");
        }
        return accountId;
    }

    @Override
    @Transactional(propagation=Propagation.MANDATORY)
    public Result disburse(Command c) {
        if(c==null || c.returnCaseId()==null) throw CashShiftService.bad("REFUND_CASE_REQUIRED");
        var actor=funds.require(c.merchantId(),c.storeId(),c.returnCaseId().toString(),"SALES_REFUND_EXECUTE");
        var order=orders.lockForPayment(c.orderId(),c.storeId()).orElseThrow(CashFundingService::denied);
        if(!Objects.equals(c.merchantId(),order.merchantId()) || !Objects.equals(c.storeId(),order.storeId())) throw CashShiftService.conflict("PAID_CASH_ORDER_REQUIRED");
        var approval=approvals.lock(c.returnCaseId(),c.merchantId(),c.storeId()).orElseThrow(CashFundingService::denied);
        if(!c.orderId().equals(approval.orderId()) || !c.merchantId().equals(approval.merchantId()) || !c.storeId().equals(approval.storeId())) throw CashFundingService.denied();
        // 6A-5b: case co ke hoach phan bo thi so chi tien mat la tong phan
        // tien mat cua ke hoach (don COMPLETED/ket hop khong con bat PAID+CASH
        // va mot payment bang tong don); case cu giu nguyen duong mot kenh.
        boolean allocated=approval.cashRefundAmount()!=null;
        if(allocated) {
            if(!Set.of("PAID","COMPLETED").contains(order.status())) throw CashShiftService.conflict("PAID_CASH_ORDER_REQUIRED");
        } else if(!"PAID".equals(order.status()) || !"CASH".equals(order.paymentMethod())) {
            throw CashShiftService.conflict("PAID_CASH_ORDER_REQUIRED");
        }
        CashFundingService.validate(c.amount(),order.currencyCode());
        var expectedCash=allocated?approval.cashRefundAmount():approval.approvedAmount();
        var prior=store.refund(c.returnCaseId(),c.merchantId(),c.storeId());
        if(prior.isPresent()) {
            var p=prior.get();
            if(!c.orderId().equals(p.orderId()) || c.amount().compareTo(p.amount())!=0 || !Objects.equals(order.currencyCode(),p.currencyCode()) || expectedCash==null || expectedCash.compareTo(p.amount())!=0) throw CashShiftService.conflict("REFUND_REPLAY_CONFLICT");
            requirePriorOut(c, order.currencyCode());
            return result(p);
        }
        UUID originalPaymentId;
        java.util.List<CashShiftStore.PaidCash> payments;
        if(allocated) {
            if(!Set.of("APPROVED","PENDING_DISBURSEMENT").contains(approval.refundStatus()) || approval.approvedAmount()==null || expectedCash.signum()<=0 || c.amount().compareTo(expectedCash)!=0 || approval.actualRefundedAmount()==null || approval.actualRefundedAmount().compareTo(approval.approvedAmount())>0) throw CashShiftService.conflict("ONE_FULL_APPROVED_REFUND_REQUIRED");
            payments=store.paidCashForUpdate(c.orderId(),c.storeId());
            originalPaymentId=payments.size()==1?payments.getFirst().id():null;
            var paidCashTotal=payments.stream().map(CashShiftStore.PaidCash::amount).filter(Objects::nonNull).reduce(java.math.BigDecimal.ZERO,java.math.BigDecimal::add);
            if(store.refundedForOrder(c.orderId(),c.merchantId(),c.storeId()).add(c.amount()).compareTo(paidCashTotal)>0) throw CashShiftService.conflict("ORIGINAL_PAYMENT_REFUND_LIMIT_EXCEEDED");
        } else {
            if(!Set.of("APPROVED","PENDING_DISBURSEMENT").contains(approval.refundStatus()) || approval.actualRefundedAmount()==null || approval.actualRefundedAmount().signum()!=0 || approval.approvedAmount()==null || c.amount().compareTo(approval.approvedAmount())!=0) throw CashShiftService.conflict("ONE_FULL_APPROVED_REFUND_REQUIRED");
            payments=store.paidCashForUpdate(c.orderId(),c.storeId());
            if(payments.size()!=1 || payments.getFirst().amount()==null || payments.getFirst().amount().compareTo(order.totalAmount())!=0) throw CashShiftService.conflict("ORIGINAL_CASH_PAYMENT_UNVERIFIED");
            var paid=payments.getFirst();
            if(store.refundedAmount(paid.id()).add(c.amount()).compareTo(paid.amount())>0) throw CashShiftService.conflict("ORIGINAL_PAYMENT_REFUND_LIMIT_EXCEEDED");
            originalPaymentId=paid.id();
        }
        // Khoa quy TRUOC khoa ca, cung thu tu checkout (quy -> ca) de tranh
        // khoa cheo; confirm OUT sau nay khoa lai cung dong trong cung transaction.
        UUID accountId=resolveOriginalCashAccount(c,order.currencyCode(),payments);
        var account=moneyAccounts.findByIdForUpdate(accountId)
                .filter(a->c.merchantId().equals(a.getMerchantId()))
                .orElseThrow(()->CashShiftService.conflict("ORIGINAL_CASH_FUND_UNVERIFIED"));
        if(!"CASH".equals(account.getAccountType()) || !"ACTIVE".equals(account.getStatus())
                || !Objects.equals(order.currencyCode(),account.getCurrency())
                || (account.getStoreId()!=null && !account.getStoreId().equals(c.storeId())))
            throw CashShiftService.conflict("ORIGINAL_CASH_FUND_UNVERIFIED");
        // Serialize all balance-changing cash journal, receipt capture and close operations for this cashier.
        store.lock(c.merchantId(),c.storeId(),actor.keycloakUserId());
        String zone=ordersZone(c.storeId());
        var shift=store.findDate(c.merchantId(),c.storeId(),actor.keycloakUserId(),LocalDate.now(ZoneId.of(zone)))
                .orElseThrow(()->CashShiftService.conflict("CURRENT_OPEN_CASH_SHIFT_REQUIRED"));
        CashFundingService.openToday(shift);
        if(!zone.equals(shift.zoneId())) throw CashShiftService.conflict("CASH_SHIFT_TIMEZONE_CHANGED");
        var now=Instant.now();
        var sales=store.eligible(shift.merchantId(),shift.storeId(),shift.cashierId(),shift.periodStart(),now);
        if(store.pendingForPeriod(shift.merchantId(),shift.storeId(),shift.cashierId(),shift.periodStart(),now)) throw CashShiftService.conflict("UNRESOLVED_CASH_EVIDENCE");
        var position=CashLedgerMath.position(shift,sales,store.cashEntries(shift.id()));
        if(position.currencyCode()!=null && !order.currencyCode().equals(position.currencyCode())) throw CashShiftService.conflict("REFUND_CURRENCY_MISMATCH");
        if(position.expectedCash().compareTo(c.amount())<0) return new Result("INSUFFICIENT_FUNDS",null,shift.id(),c.amount(),order.currencyCode(),actor.membershipId(),null);
        var refund=new CashShiftStore.Refund(UUID.randomUUID(),c.returnCaseId(),c.orderId(),c.merchantId(),c.storeId(),shift.id(),c.amount(),order.currencyCode(),actor.membershipId(),now);
        store.refund(shift,refund,originalPaymentId);
        store.cashEntry(shift,new CashLedgerEntry(UUID.randomUUID(),shift.id(),"REFUND_CASH_OUT",c.amount(),order.currencyCode(),actor.keycloakUserId(),null,actor.membershipId(),now,refund.id(),"REFUND:"+c.returnCaseId(),"Cash refund "+c.returnCaseId()));
        // Dung mot dong OUT cho phan tien mat, cung transaction voi giao dich
        // hoan + dong chi ca; loi/thieu tien thi rollback toan bo, khong de
        // REFUNDED hay dong chi ca le. Phan giam no khong sinh OUT o day.
        var out=moneyMovements.confirm(c.merchantId(),actor.membershipId(),
                new com.posadvance.platform.finance.api.MoneyMovementApi.ConfirmCommand(
                        accountId,
                        com.posadvance.platform.finance.api.MoneyMovementApi.Direction.OUT,
                        c.amount(),order.currencyCode(),
                        com.posadvance.platform.finance.api.MoneyMovementApi.SourceType.REFUND,
                        refundSourceKey(c.returnCaseId()),c.returnCaseId().toString(),null,
                        "Chi hoan tien mat don "+c.orderId()));
        if(!"CONFIRMED".equals(out.status()) || out.duplicate())
            throw CashShiftService.conflict("REFUND_FUND_RECONCILIATION_REQUIRED");
        funds.refresh(shift); // failure rolls back ledger and ReturnCase together
        return result(refund);
    }
    private String ordersZone(String storeId) {
        // Store owner is authoritative; never infer a timezone from browser or JVM defaults.
        var a=actors.current();
        return merchants.findStoreTimeZone(a.merchantId(),storeId).orElseThrow(()->CashShiftService.conflict("STORE_TIMEZONE_REQUIRED"));
    }
    private final com.posadvance.platform.merchant.api.merchant.MerchantQueryApi merchants;
    private static Result result(CashShiftStore.Refund p){return new Result("DISBURSED",p.id(),p.shiftId(),p.amount(),p.currencyCode(),p.actorMembershipId(),p.confirmedAt());}
}
