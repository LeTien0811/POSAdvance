package com.posadvance.platform.order.internal.credit;
import jakarta.persistence.*; import java.math.BigDecimal; import java.time.Instant; import java.util.UUID;
/** Nghĩa vụ công nợ/cọc gắn đơn (DEC-10): chỉ tạo từ bằng chứng thật (đơn đã chốt +
 *  điều khoản tín dụng), không tạo obligation nháp. Finance sở hữu movement/allocation. */
@Entity @Table(name="order_credit_obligations",schema="order_schema",
  uniqueConstraints=@UniqueConstraint(name="uq_order_credit_source",columnNames={"merchant_id","source_key"}))
public class OrderCreditObligation {
    @Id private UUID id;
    @Column(name="merchant_id",nullable=false,updatable=false) private String merchantId;
    @Column(name="order_id",nullable=false,updatable=false) private UUID orderId;
    @Column(name="customer_id",updatable=false) private UUID customerId;
    @Column(name="source_key",nullable=false,updatable=false) private String sourceKey;
    @Column(nullable=false,updatable=false) private String kind; // CREDIT | DEPOSIT
    @Column(name="total_amount",nullable=false,precision=19,scale=4,updatable=false) private BigDecimal totalAmount;
    @Column(name="settled_amount",nullable=false,precision=19,scale=4) private BigDecimal settledAmount=BigDecimal.ZERO;
    @Column(name="finance_obligation_id") private UUID financeObligationId;
    @Column(nullable=false) private String status="OPEN";
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected OrderCreditObligation() {}
    public OrderCreditObligation(String merchantId,UUID orderId,UUID customerId,String sourceKey,
                                 String kind,BigDecimal totalAmount){
        this.id=UUID.randomUUID();this.merchantId=merchantId;this.orderId=orderId;this.customerId=customerId;
        this.sourceKey=sourceKey;this.kind=kind;this.totalAmount=totalAmount;this.createdAt=Instant.now();
    }
    public UUID getId(){return id;} public String getMerchantId(){return merchantId;}
    public UUID getOrderId(){return orderId;} public UUID getCustomerId(){return customerId;}
    public String getSourceKey(){return sourceKey;} public String getKind(){return kind;}
    public BigDecimal getTotalAmount(){return totalAmount;}
    public BigDecimal getSettledAmount(){return settledAmount;} public String getStatus(){return status;}
    public UUID getFinanceObligationId(){return financeObligationId;}
    public void linkFinanceObligation(UUID id){this.financeObligationId=id;}
    /** Cộng phần đã thanh toán thật; không vượt tổng nghĩa vụ. */
    public void applySettlement(BigDecimal amount){
        if(amount.signum()<=0) throw new IllegalArgumentException("amount must be positive");
        settledAmount=settledAmount.add(amount);
        if(settledAmount.compareTo(totalAmount)>0)
            throw new IllegalStateException("SETTLEMENT_EXCEEDS_OBLIGATION");
        status=settledAmount.compareTo(totalAmount)>=0?"SETTLED":"PARTIALLY_SETTLED";
    }
}
