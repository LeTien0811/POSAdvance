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

    @Transactional(readOnly = true)
    @com.posadvance.platform.common.security.RequirePermission(action = "ORDER_RECEIPT", resourceType = "ORDER", resourceIdParam = "id")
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
        requireReceiptDecision(authorization.checkPermission(merchantId, user, "ORDER_RECEIPT"), actor);
        var order = repository.findById(id).orElseThrow(() -> new OrderNotFoundException("Không tìm thấy đơn hàng"));
        if (!merchantId.equals(order.getMerchantId()))
            throw new OrderNotFoundException("Không tìm thấy đơn hàng");
        requireReceiptDecision(authorization.authorize("ORDER_RECEIPT", "ORDER", id.toString(),
                merchantId, order.getStoreId()), actor);
        requireReceiptDecision(authorization.checkStoreAccess(user, order.getStoreId()), actor);
        return renderSnapshot(order, merchantId);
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
        var lines = order.getItems().stream().map(item -> {
            if (item.getId() == null || item.getProductName() == null || item.getQuantity() == null ||
                    item.getQuantity().signum() <= 0 || item.getUnitPrice() == null || item.getLineTotal() == null ||
                    item.getUnitPrice().signum() < 0 || item.getLineTotal().signum() < 0) throw incomplete();
            return new OrderReceiptResponse.Line(item.getId(),item.getProductName(),item.getSku(),item.getBaseUnit(),
                    decimal(item.getQuantity()),decimal(item.getUnitPrice()),decimal(item.getLineTotal()),
                    decimal(item.getAllocatedOrderDiscount()),recordedTax ? decimal(item.getVatAmount()) : null,
                    decimal(item.getBaseUnitPrice()),decimal(item.getLineDiscountTotal()));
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
                recordedTax ? decimal(order.getTotalVatAmount()) : null,recordedTax ? "RECORDED_SNAPSHOT" : "NOT_VERIFIED",
                lines,java.util.List.copyOf(warnings));
    }
    private static String decimal(BigDecimal value) { return value == null ? null : value.toPlainString(); }
    private static BusinessException incomplete() {
        return new BusinessException("RECEIPT_SNAPSHOT_INCOMPLETE: Không đủ dữ liệu gốc để in phiếu", HttpStatus.CONFLICT);
    }
}
