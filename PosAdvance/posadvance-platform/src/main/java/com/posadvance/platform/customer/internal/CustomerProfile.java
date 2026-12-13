package com.posadvance.platform.customer.internal;
import jakarta.persistence.*; import java.time.Instant; import java.util.UUID;
/** Khách hàng thuộc một Merchant; khóa tự nhiên là (merchant, tên chuẩn hóa, SĐT chuẩn hóa). */
@Entity @Table(name="customer_profiles", schema="customer_schema",
  uniqueConstraints=@UniqueConstraint(name="uq_customer_merchant_name_phone",
    columnNames={"merchant_id","normalized_name","normalized_phone"}))
public class CustomerProfile {
    @Id private UUID id;
    @Column(name="merchant_id",nullable=false,updatable=false) private String merchantId;
    @Column(nullable=false) private String name;
    @Column(name="normalized_name",nullable=false,updatable=false) private String normalizedName;
    @Column(nullable=false) private String phone;
    @Column(name="normalized_phone",nullable=false,updatable=false) private String normalizedPhone;
    @Column(name="follow_up_due_date") private java.time.LocalDate followUpDueDate;
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected CustomerProfile() {}
    public CustomerProfile(String merchantId,String name,String normalizedName,String phone,String normalizedPhone){
        this.id=UUID.randomUUID(); this.merchantId=merchantId; this.name=name;
        this.normalizedName=normalizedName; this.phone=phone; this.normalizedPhone=normalizedPhone;
        this.createdAt=Instant.now();
    }
    public UUID getId(){return id;} public String getMerchantId(){return merchantId;}
    public String getName(){return name;} public String getPhone(){return phone;}
    /** Mặc định nhắc theo dõi = ngày nghiệp vụ + 1 khi chưa có ngày tường minh (DEC-10), không phải lời hứa. */
    public void scheduleDefaultFollowUp(java.time.LocalDate businessDate){
        if(followUpDueDate==null) followUpDueDate=businessDate.plusDays(1);
    }
    public java.time.LocalDate getFollowUpDueDate(){return followUpDueDate;}
}
