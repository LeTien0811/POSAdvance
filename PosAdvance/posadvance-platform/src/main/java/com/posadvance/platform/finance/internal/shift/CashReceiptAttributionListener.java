package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.finance.api.event.PaymentCompletedEvent;
import com.posadvance.platform.finance.api.query.PaymentOrderLookup;
import com.posadvance.platform.finance.internal.repository.PaymentTransactionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
@RequiredArgsConstructor
public class CashReceiptAttributionListener {
    private final CashShiftProperties properties;
    private final CashShiftStore shifts;
    private final PaymentOrderLookup orders;
    private final PaymentTransactionRepository payments;
    private final com.posadvance.platform.merchant.api.merchant.MerchantQueryApi merchants;

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void completed(PaymentCompletedEvent event) {
        if (!properties.isEnabled() || !"CASH".equalsIgnoreCase(event.paymentMethod()))
            return;
        var order = orders.findForPayment(event.orderId(), event.storeId())
                .filter(o -> event.merchantId().equals(o.merchantId()))
                .orElseThrow(() -> new IllegalStateException("Missing authoritative sale attribution"));
        var rows = payments.findByOrderIdIn(java.util.List.of(event.orderId())).stream()
                .filter(p -> event.storeId().equals(p.getStoreId()) && "CASH".equalsIgnoreCase(p.getPaymentMethod())
                        && "SUCCESS".equalsIgnoreCase(p.getStatus()))
                .toList();
        if (rows.size() != 1 || event.amount() == null || event.completedAt() == null
                || rows.getFirst().getAmount().compareTo(event.amount()) != 0)
            throw new IllegalStateException("Cash attribution requires exactly one matching successful Payment");
        String cashier = order.cashierKeycloakUserId();
        if (cashier != null && cashier.isBlank())
            cashier = null;
        if (cashier != null && !cashier.isBlank())
            shifts.lock(event.merchantId(), event.storeId(), cashier);
        var zone = merchants.findStoreTimeZone(event.merchantId(), event.storeId());
        String unresolved = zone.isEmpty() || order.createdAt() == null ? "BUSINESS_DATE_UNVERIFIED"
                : order.createdAt().atZone(java.time.ZoneId.of(zone.get())).toLocalDate()
                        .equals(event.completedAt().atZone(java.time.ZoneId.of(zone.get())).toLocalDate()) ? null
                                : "PAYMENT_OTHER_BUSINESS_DATE";
        shifts.capture(rows.getFirst().getId(), event.orderId(), event.merchantId(), event.storeId(), cashier,
                event.amount(), event.completedAt(), order.currencyCode(), unresolved);
    }
}
