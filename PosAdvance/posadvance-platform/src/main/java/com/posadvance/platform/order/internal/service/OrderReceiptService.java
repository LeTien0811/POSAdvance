package com.posadvance.platform.order.internal.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.order.internal.dto.response.OrderReceiptResponse;
import com.posadvance.platform.order.internal.exception.OrderNotFoundException;
import com.posadvance.platform.order.internal.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderReceiptService {
    private final com.posadvance.platform.authorization.api.AuthorizationApi authorization;
    private final com.posadvance.platform.common.context.CurrentActorContextProvider actors;
    private final OrderRepository repository;
    private final MerchantQueryApi merchants;
    private final ObjectMapper mapper;
    private com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void paymentAllocationContract(
            com.posadvance.platform.order.internal.repository.OrderPaymentAllocationRepository paymentAllocations) {
        this.paymentAllocations = paymentAllocations;
    }

    @Transactional(readOnly = true)
    public OrderReceiptResponse read(UUID id, String merchantId) {
        var actor = actors.current();
        String user = com.posadvance.platform.common.security.SecurityUtils.getCurrentKeycloakUserId();
        if (actor == null || user == null || user.isBlank() || !user.equals(actor.keycloakUserId())
                || actor.membershipId() == null || merchantId == null || !merchantId.equals(actor.merchantId()))
            throw receiptDenied();
        var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) throw receiptDenied();
        if (authentication instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken jwt) {
            String tokenMerchant = jwt.getToken().getClaimAsString("merchant_id");
            if (tokenMerchant != null && !tokenMerchant.isBlank() && !merchantId.equals(tokenMerchant)) throw receiptDenied();
        }
        var order = repository.findById(id).orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng"));
        if (!merchantId.equals(order.getMerchantId()))
            throw new OrderNotFoundException("Không tìm thấy đơn hàng");
        String store = order.getStoreId();
        if (store == null || store.isBlank()) throw receiptDenied();
        requireReceiptDecision(authorization.checkStoreAccess(user, store), actor);
        boolean merchantWide = !actor.nativeStore()
                && ("MERCHANT".equals(actor.membershipScope()) || "GROUP".equals(actor.membershipScope()))
                && allowed(authorization.authorize("ORDER_READ", "MERCHANT", merchantId, merchantId, null), actor);
        if (!merchantWide) {
            if (!store.equals(actor.storeId())) throw receiptDenied();
            boolean broad = allowed(authorization.authorize("ORDER_READ_STORE", "STORE", store, merchantId, store), actor);
            boolean legacyReceipt = allowed(authorization.authorize("ORDER_RECEIPT", "ORDER", id.toString(), merchantId, store), actor);
            boolean own = user.equals(order.getCashierKeycloakUserId()) &&
                    (allowed(authorization.authorize("ORDER_READ_OWN", "ORDER", id.toString(), merchantId, store), actor)
                    || allowed(authorization.authorize("ORDER_READ", "ORDER", id.toString(), merchantId, store), actor));
            if (!broad && !legacyReceipt && !own) throw receiptDenied();
            // 6A-4b: thu ngan in lai don cua minh da PAID/COMPLETED ke
            // ca thanh toan ket hop/ghi no; allocation nam tren bien nhan.
            if (!broad && !legacyReceipt && order.getStatus() != com.posadvance.platform.order.internal.enums.OrderStatus.PAID
                    && order.getStatus() != com.posadvance.platform.order.internal.enums.OrderStatus.COMPLETED)
                throw new BusinessException("OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER", HttpStatus.CONFLICT);
        }
        return renderSnapshot(order, merchantId);
    }

    private static boolean allowed(
            com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision,
            com.posadvance.platform.common.context.CurrentActorContext actor) {
        return decision != null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private static void requireReceiptDecision(
            com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision,
            com.posadvance.platform.common.context.CurrentActorContext actor) {
        if (decision == null || !decision.allowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId())) throw receiptDenied();
    }

    private static BusinessException receiptDenied() {
        return new BusinessException("ORDER_RECEIPT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    // Module-internal renderer: callers must complete resource authorization first.
    OrderReceiptResponse renderSnapshot(com.posadvance.platform.order.internal.entity.Order order, String merchantId) {
        var store = merchants.findStoreReceiptPresentation(order.getStoreId())
                .filter(s -> merchantId.equals(s.merchantId()) && order.getStoreId().equals(s.storeId()))
                .orElseThrow(OrderReceiptService::incomplete);
        if (order.getStatus() == null || order.getCreatedAt() == null || order.getTotalAmount() == null ||
                order.getTotalAmount().signum() < 0 || order.getItems() == null || order.getItems().isEmpty()) throw incomplete();
        boolean recordedTax = "CALCULATED".equals(order.getTaxCalculationStatus()) && order.getTaxQuoteSnapshot() != null;
        boolean direct = "DIRECT_METHOD".equals(order.getTaxCalculationMethod());
        var lines = order.getItems().stream().map(item -> {
            if (item.getId() == null || item.getProductName() == null || item.getQuantity() == null ||
                    item.getQuantity().signum() <= 0 || item.getUnitPrice() == null || item.getLineTotal() == null ||
                    item.getUnitPrice().signum() < 0 || item.getLineTotal().signum() < 0) throw incomplete();
            return new OrderReceiptResponse.Line(item.getId(),item.getProductName(),item.getSku(),
                    item.getSellingUnit() != null ? item.getSellingUnit() : item.getBaseUnit(),
                    decimal(item.getSellingQuantity() != null ? item.getSellingQuantity() : item.getQuantity()),
                    decimal(item.getUnitPrice()),decimal(item.getLineTotal()),
                    decimal(item.getAllocatedOrderDiscount()),
                    !direct && (recordedTax || item.getVatClassificationCode() != null) ? decimal(item.getVatAmount()) : null,
                    decimal(item.getBaseUnitPrice()),decimal(item.getLineDiscountTotal()),decimal(item.getDirectTurnoverVatAmount()));
        }).toList();
        var warnings = new ArrayList<String>();
        if("RESERVATION".equals(order.getInventoryFulfillmentMode()) && !java.util.Set.of("COMMITTED","NO_PHYSICAL_STOCK_REQUIRED").contains(order.getInventoryFulfillmentStatus()==null?"UNKNOWN":order.getInventoryFulfillmentStatus()))
            warnings.add("Đã ghi nhận thanh toán; xuất kho chưa hoàn thành, cần đối soát. Phiếu này không xác nhận đã giao hàng.");
        warnings.add("Tên và đầu/cuối phiếu dùng cấu hình cửa hàng hiện tại; chưa có snapshot pháp nhân lúc bán.");
        String currency = order.getCurrencyCode();
        if (order.getTaxQuoteSnapshot() != null) {
            try {
                var snapshot = mapper.readTree(order.getTaxQuoteSnapshot());
                if (!order.getId().toString().equals(snapshot.path("orderId").asText()) ||
                        !merchantId.equals(snapshot.path("merchantId").asText()) ||
                        !order.getStoreId().equals(snapshot.path("storeId").asText())) throw incomplete();
                String candidate = snapshot.path("currency").asText();
                if (candidate.matches("[A-Z]{3}")) {
                    if(currency!=null && !currency.equals(candidate))throw incomplete();
                    currency = candidate;
                }
            } catch (com.fasterxml.jackson.core.JsonProcessingException ex) { throw incomplete(); }
        }
        if (currency == null) warnings.add("Đơn hàng chưa lưu đơn vị tiền tệ trong snapshot; các số tiền được giữ nguyên, không suy đoán tiền tệ.");
        if (!recordedTax) warnings.add("Chưa có bằng chứng thuế đầy đủ; không được diễn giải là miễn thuế hoặc thuế bằng 0.");
        return new OrderReceiptResponse(order.getId(),order.getOrderCode(),merchantId,order.getStoreId(),
                store.storeName(),store.header(),store.footer(),"CURRENT_STORE_SETTINGS",order.getCreatedAt(),
                order.getStatus().name(),order.getPaymentMethod() == null ? null : order.getPaymentMethod().name(),currency,
                decimal(order.getTotalAmount()),decimal(order.getTotalOrderDiscount()),
                !direct && recordedTax ? decimal(order.getTotalVatAmount()) : null,
                direct && order.getDirectTurnoverVatAmount()!=null ? "DIRECT_TURNOVER_RECORDED" : recordedTax ? "RECORDED_SNAPSHOT" : "NOT_VERIFIED",
                lines,java.util.List.copyOf(warnings),paymentsOf(order),
                order.getTaxCalculationMethod(),decimal(order.getDirectTurnoverVatAmount()));
    }
    private java.util.List<OrderReceiptResponse.Payment> paymentsOf(
            com.posadvance.platform.order.internal.entity.Order order) {
        if (paymentAllocations == null)
            return java.util.List.of();
        return paymentAllocations.findByOrderIdOrderBySequenceNoAsc(order.getId()).stream()
                .map(a -> new OrderReceiptResponse.Payment(
                        a.getPaymentMethod().name(), decimal(a.getAmount()), a.getReference()))
                .toList();
    }
    private static String decimal(BigDecimal value) { return value == null ? null : value.toPlainString(); }
    private static BusinessException incomplete() {
        return new BusinessException("RECEIPT_SNAPSHOT_INCOMPLETE: Không đủ dữ liệu gốc để in phiếu", HttpStatus.CONFLICT);
    }
}
