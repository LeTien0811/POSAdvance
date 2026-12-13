package com.posadvance.platform.supplier.internal;
import jakarta.persistence.*; import java.time.Instant; import java.util.UUID;
@Entity @Table(name="supplier_profiles",schema="supplier_schema")
public class SupplierProfile {
    @Id private UUID id;
    @Column(name="merchant_id",nullable=false,updatable=false) private String merchantId;
    @Column(nullable=false) private String name;
    private String phone; @Column(name="tax_code") private String taxCode;
    @Column(nullable=false) private String status="ACTIVE";
    @Column(name="created_at",nullable=false,updatable=false) private Instant createdAt;
    protected SupplierProfile() {}
    public SupplierProfile(String merchantId,String name,String phone,String taxCode){
        this.id=UUID.randomUUID();this.merchantId=merchantId;this.name=name;this.phone=phone;
        this.taxCode=taxCode;this.createdAt=Instant.now();
    }
    public void deactivate(){status="INACTIVE";}
    public UUID getId(){return id;} public String getMerchantId(){return merchantId;}
    public String getName(){return name;} public String getPhone(){return phone;}
    public String getTaxCode(){return taxCode;} public String getStatus(){return status;}
}
