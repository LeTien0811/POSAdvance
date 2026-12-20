package com.posadvance.platform.order.api.cart;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import com.posadvance.platform.catalog.api.dto.PriceQuoteResponse;

public final class CartContracts {
    private CartContracts() {}
    public record Create(@NotBlank String storeId,@NotBlank @Size(max=120) String requestKey,String customerId) {}
    public record Version(@Min(1) long expectedVersion) {}
    /** unitCode là đơn vị bán đã chọn; bỏ trống dùng đơn vị cơ sở (caller cũ). */
    public record Add(@Min(1) long expectedVersion,@NotBlank @Size(max=120) String requestKey,@NotBlank String productId,@NotNull BigDecimal quantity,@Size(max=32) String unitCode) {
        public Add(long expectedVersion,String requestKey,String productId,BigDecimal quantity){this(expectedVersion,requestKey,productId,quantity,null);}
    }
    /** unitCode khác dòng hiện tại nghĩa là đổi đơn vị, quantity là số theo đơn vị mới. */
    public record Quantity(@Min(1) long expectedVersion,@NotNull BigDecimal quantity,@Size(max=32) String unitCode) {
        public Quantity(long expectedVersion,BigDecimal quantity){this(expectedVersion,quantity,null);}
    }
    /**
     * Tính tiền một dòng giỏ do Backend tính (6A-3): giá bốn tầng đúng
     * đơn vị -> khuyến mãi đúng đơn vị/số lượng -> VAT động sau
     * khuyến mãi qua TaxCalculationFacade. Tiền BigDecimal scale 2.
     * sellableQuantity null = không giới hạn tồn (SERVICE/không theo
     * dõi tồn); sufficientStock chỉ cảnh báo ở giỏ, chặn cứng thiếu
     * tồn tại Freeze (6A-4).
     */
    public record LineCalculation(String productId,String unitCode,BigDecimal quantity,
            BigDecimal conversionRate,String baseUnitCode,BigDecimal baseQuantity,
            BigDecimal unitPrice,String priceTier,String priceRuleId,String currencyCode,
            String promotionId,String promotionName,BigDecimal nominalUnitDiscount,
            BigDecimal appliedUnitDiscount,Boolean cappedByLegalLimit,Boolean concentratedProgram,
            BigDecimal unitPriceAfterDiscount,BigDecimal lineSubtotal,BigDecimal lineDiscountTotal,
            BigDecimal lineNetTotal,String vatClassificationCode,String vatTaxTreatment,
            BigDecimal vatRatePercent,BigDecimal vatRateFraction,String vatEinvoiceTaxCode,
            String taxCategory,String taxRateCode,BigDecimal taxableBase,BigDecimal vatAmount,
            BigDecimal linePayable,BigDecimal sellableQuantity,boolean sufficientStock,
            Boolean trackInventory,String productKind,String productName,String sku,
            Long promotionVersion,String promotionItemId,
            String taxCalculationMethod, com.posadvance.platform.accounting.api.tax.DirectTurnoverEvidence directTurnover) {
        public LineCalculation(String productId,String unitCode,BigDecimal quantity,
            BigDecimal conversionRate,String baseUnitCode,BigDecimal baseQuantity,
            BigDecimal unitPrice,String priceTier,String priceRuleId,String currencyCode,
            String promotionId,String promotionName,BigDecimal nominalUnitDiscount,
            BigDecimal appliedUnitDiscount,Boolean cappedByLegalLimit,Boolean concentratedProgram,
            BigDecimal unitPriceAfterDiscount,BigDecimal lineSubtotal,BigDecimal lineDiscountTotal,
            BigDecimal lineNetTotal,String vatClassificationCode,String vatTaxTreatment,
            BigDecimal vatRatePercent,BigDecimal vatRateFraction,String vatEinvoiceTaxCode,
            String taxCategory,String taxRateCode,BigDecimal taxableBase,BigDecimal vatAmount,
            BigDecimal linePayable,BigDecimal sellableQuantity,boolean sufficientStock){
            this(productId,unitCode,quantity,conversionRate,baseUnitCode,baseQuantity,unitPrice,priceTier,priceRuleId,currencyCode,
                promotionId,promotionName,nominalUnitDiscount,appliedUnitDiscount,cappedByLegalLimit,concentratedProgram,
                unitPriceAfterDiscount,lineSubtotal,lineDiscountTotal,lineNetTotal,vatClassificationCode,vatTaxTreatment,
                vatRatePercent,vatRateFraction,vatEinvoiceTaxCode,taxCategory,taxRateCode,taxableBase,vatAmount,
                linePayable,sellableQuantity,sufficientStock,null,null,null,null,null,null,null,null);
        }
    }
    /** Tổng giỏ khớp tổng dòng; payable gồm VAT theo chính sách giá của Chuỗi. */
    public record Totals(BigDecimal subtotal,BigDecimal promotionDiscountTotal,BigDecimal netTotal,
            BigDecimal taxableBase,BigDecimal vatTotal,BigDecimal payableTotal,String currencyCode,
            BigDecimal directTurnoverVatAmount) {
        public Totals(BigDecimal subtotal,BigDecimal promotionDiscountTotal,BigDecimal netTotal,
                BigDecimal taxableBase,BigDecimal vatTotal,BigDecimal payableTotal,String currencyCode) {
            this(subtotal,promotionDiscountTotal,netTotal,taxableBase,vatTotal,payableTotal,currencyCode,null);
        }
    }
    public record Customer(@Min(1) long expectedVersion,String customerId) {}
    public record Consume(@Min(1) long expectedVersion,@NotNull UUID preparationId) {}
    /** Mot phan thanh toan 6A-4b: chi CASH/MANUAL_TRANSFER/DEBT, toi da 2 phan. */
    public record Payment(@NotBlank @Size(max=32) String method,@NotNull BigDecimal amount,@Size(max=255) String reference) {}
    /** Checkout confirm/fulfill tren gio FROZEN: tong payments = tong evidence. */
    public record Checkout(@Min(1) long expectedVersion,@NotNull UUID preparationId,
                           @NotNull @Size(max=2) List<@Valid Payment> payments) {
        public Checkout { payments=payments==null?List.of():List.copyOf(payments); }
    }
    public record CheckoutResult(View cart,UUID orderId,String orderCode,List<Payment> payments,
                                 boolean debtLimitWarning) {
        public CheckoutResult { payments=payments==null?List.of():List.copyOf(payments); }
    }
    /** Freeze (6A-4a): chot evidence + claim khuyen mai + giu ton TTL 15 phut. */
    public record Freeze(@Min(1) long expectedVersion) {}
    /** Unfreeze: nha ton + suat khuyen mai ngay, gio quay ve ACTIVE. */
    public record Unfreeze(@Min(1) long expectedVersion) {}
    /**
     * Ket qua freeze: evidence bat bien kem han giu va dinh danh giu
     * ton/claim. remainingSeconds tinh tu gio server tai thoi diem
     * tra response, kep >= 0 (6B-1-BE): FE dem nguoc tu moc nay,
     * khong lay dong ho may tram so truc tiep voi frozenExpiresAt.
     */
    public record Frozen(Preparation preparation,Instant frozenExpiresAt,UUID reservationId,UUID frozenOrderId,
                         Long remainingSeconds) {
        public Frozen(Preparation preparation,Instant frozenExpiresAt,UUID reservationId,UUID frozenOrderId){
            this(preparation,frozenExpiresAt,reservationId,frozenOrderId,
                    calculateRemainingSeconds(frozenExpiresAt,Instant.now()));
        }
    }
    /** Giay con lai toi han giu gio chot; null khi khong co han, khong am. */
    public static Long calculateRemainingSeconds(Instant frozenExpiresAt,Instant now){
        if(frozenExpiresAt==null||now==null) return null;
        return Math.max(0L,java.time.Duration.between(now,frozenExpiresAt).getSeconds());
    }
    /** Don vi ban ACTIVE cua san pham trong gio (6B-1A-FIX2): FE dung
     * dropdown doi don vi sau F5 ke ca khi san pham khong nam tren
     * trang catalog hien tai. */
    public record AvailableUnit(String unitCode,String displayName,BigDecimal conversionFactor) {}
    public record Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,
                       String snapshotId,String evaluationId,PriceQuoteResponse quote,UUID configurationId,
                       String unitCode,BigDecimal conversionRate,String baseUnitCode,BigDecimal baseQuantity,
                       LineCalculation calculation,List<AvailableUnit> availableUnits) {
        public Line { availableUnits=availableUnits==null?List.of():List.copyOf(availableUnits); }
        public Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,String snapshotId,String evaluationId,PriceQuoteResponse quote,UUID configurationId,String unitCode,BigDecimal conversionRate,String baseUnitCode,BigDecimal baseQuantity,LineCalculation calculation){this(id,productId,quantity,status,version,quantityRevision,snapshotId,evaluationId,quote,configurationId,unitCode,conversionRate,baseUnitCode,baseQuantity,calculation,List.of());}
        public Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,String snapshotId,String evaluationId,PriceQuoteResponse quote){this(id,productId,quantity,status,version,quantityRevision,snapshotId,evaluationId,quote,null,null,null,null,null,null);}
        public Line(UUID id,String productId,BigDecimal quantity,String status,long version,long quantityRevision,String snapshotId,String evaluationId,PriceQuoteResponse quote,UUID configurationId){this(id,productId,quantity,status,version,quantityRevision,snapshotId,evaluationId,quote,configurationId,null,null,null,null,null);}
    }
    public record View(UUID id,String merchantId,String storeId,String membershipId,String membershipDomain,String creatorId,
                       String customerId,String status,long version,Instant createdAt,Instant updatedAt,Instant expiresAt,
                       UUID preparationId,UUID orderId,List<Line> lines,Totals totals,
                       Instant frozenExpiresAt,UUID reservationId,UUID frozenOrderId,Long remainingSeconds) {
        public View { lines=List.copyOf(lines); }
        public View(UUID id,String merchantId,String storeId,String membershipId,String membershipDomain,String creatorId,
                       String customerId,String status,long version,Instant createdAt,Instant updatedAt,Instant expiresAt,
                       UUID preparationId,UUID orderId,List<Line> lines,Totals totals,
                       Instant frozenExpiresAt,UUID reservationId,UUID frozenOrderId){
            this(id,merchantId,storeId,membershipId,membershipDomain,creatorId,customerId,status,version,createdAt,updatedAt,expiresAt,
                preparationId,orderId,lines,totals,frozenExpiresAt,reservationId,frozenOrderId,
                calculateRemainingSeconds(frozenExpiresAt,Instant.now()));
        }
        public View(UUID id,String merchantId,String storeId,String membershipId,String membershipDomain,String creatorId,
                       String customerId,String status,long version,Instant createdAt,Instant updatedAt,Instant expiresAt,
                       UUID preparationId,UUID orderId,List<Line> lines,Totals totals){
            this(id,merchantId,storeId,membershipId,membershipDomain,creatorId,customerId,status,version,createdAt,updatedAt,expiresAt,
                preparationId,orderId,lines,totals,null,null,null);
        }
        public View(UUID id,String merchantId,String storeId,String membershipId,String membershipDomain,String creatorId,
                       String customerId,String status,long version,Instant createdAt,Instant updatedAt,Instant expiresAt,
                       UUID preparationId,UUID orderId,List<Line> lines){this(id,merchantId,storeId,membershipId,membershipDomain,creatorId,customerId,status,version,createdAt,updatedAt,expiresAt,preparationId,orderId,lines,null);}
    }
    public record Summary(UUID id,String storeId,String status,long version,String customerId,Instant updatedAt,
                          Instant frozenExpiresAt,Long remainingSeconds) {
        public Summary(UUID id,String storeId,String status,long version,String customerId,Instant updatedAt){
            this(id,storeId,status,version,customerId,updatedAt,null,null);
        }
    }
    /**
     * Gio hien hanh duy nhat cua thu ngan tai Diem (6B-1-BE): uu tien
     * FROZEN con han truoc ACTIVE/PREPARED, moi nhat trong cung muc
     * uu tien. cart=null khi chua co gio nao dang mo; FE tao gio moi
     * bang POST /api/v1/carts nhu cu, khong tu suy tu danh sach active.
     */
    public record CurrentCart(View cart) {}
    public record PreparedLine(UUID lineId,String productId,BigDecimal quantity,String snapshotId,String evaluationId,
                               long quantityRevision,String quoteJson,UUID configurationId,String unitCode,
                               LineCalculation calculation) {
        public PreparedLine(UUID lineId,String productId,BigDecimal quantity,String snapshotId,String evaluationId,long quantityRevision,String quoteJson){this(lineId,productId,quantity,snapshotId,evaluationId,quantityRevision,quoteJson,null,null,null);}
        public PreparedLine(UUID lineId,String productId,BigDecimal quantity,String snapshotId,String evaluationId,long quantityRevision,String quoteJson,UUID configurationId){this(lineId,productId,quantity,snapshotId,evaluationId,quantityRevision,quoteJson,configurationId,null,null);}
    }
    public record Preparation(UUID id,UUID cartId,long cartVersion,String currencyCode,BigDecimal total,
                              Instant preparedAt,List<PreparedLine> lines,Instant frozenExpiresAt,
                              UUID reservationId,UUID frozenOrderId,List<String> promotionClaimIds) {
        public Preparation { lines=List.copyOf(lines); promotionClaimIds=promotionClaimIds==null?List.of():List.copyOf(promotionClaimIds); }
        public Preparation(UUID id,UUID cartId,long cartVersion,String currencyCode,BigDecimal total,
                              Instant preparedAt,List<PreparedLine> lines){
            this(id,cartId,cartVersion,currencyCode,total,preparedAt,lines,null,null,null,List.of());
        }
    }
}
