package com.posadvance.platform.product.internal.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Persistable;

/**
 * Dot 3B Commit 1 (DEC-PROD-01): mot bang products cho ca mau SYSTEM
 * (initialProduct = true, templateCode bat buoc, baseUom/vat/kind duoc
 * de trong de System Admin bo sung dan) va san pham Merchant
 * (initialProduct = false, templateCode null, baseUom/vat/kind bat
 * buoc o DB CHECK khi du lieu sach). SKU nam tren
 * MerchantProductAssignment, barcode nam tren dong quy doi base;
 * cot cu sku/barcode/unit_code/vat_classification giu vat ly toi
 * commit don nhung entity khong map va khong dual-write nua.
 */
@Entity
@Table(name = "products", schema = "product_schema")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product implements Persistable<String> {

    // Khong @GeneratedValue: System/Customer sinh productId truoc de
    // attach media theo dung id se luu. Giu @GeneratedValue + id gan
    // san + @Version null khien Hibernate coi entity la detached
    // (PropertyValueException uninitialized version, UAT 2026-12-19).
    // Persistable + co isNewEntity theo pattern Order/ReturnCase:
    // save() di duong persist, @PrePersist sinh id neu caller chua gan
    // (duong Atomic), version null duoc Hibernate khoi tao khi insert.
    @Id
    @Column(name = "product_id")
    private String productId;

    @Transient
    @Builder.Default
    private boolean isNewEntity = true;

    @Override
    public String getId() {
        return productId;
    }

    @Override
    public boolean isNew() {
        return isNewEntity;
    }

    @PrePersist
    void assignIdIfMissing() {
        if (productId == null || productId.isBlank()) {
            productId = UUID.randomUUID().toString();
        }
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        isNewEntity = false;
    }

    @Builder.Default
    @Column(name = "initial_product", nullable = false)
    private Boolean initialProduct = false;

    /** Chi mau SYSTEM, bat bien sau tao; tien to SYS_ enforce o Service khi tao moi. */
    @Column(name = "template_code", length = 64)
    private String templateCode;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "business_activity_code", length = 64)
    private String businessActivityCode;

    /** Chi ghi tu MediaAssetApi.verifyAndAttach hoac ke thua read-only khi adopt. */
    @Column(name = "image_url", length = 1024)
    private String imageUrl;

    /** Khoa tham chieu code (SYSTEM hoac merchant_units cua dung Merchant). */
    @Column(name = "base_uom_code", length = 32)
    private String baseUomCode;

    @Builder.Default
    @Column(name = "status", nullable = false, length = 16)
    private String status = "ACTIVE";

    /** Khoa tham chieu vat_classifications.code (VAT_0/5/8/10/KCT/KKKNT). */
    @Column(name = "vat_classification_code", length = 32)
    private String vatClassificationCode;

    /** Ban chat san pham: GOODS hoac SERVICE; NULL tren mau chua khai. */
    @Column(name = "product_kind", length = 16)
    private String productKind;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    // --- Adapter tuong thich Commit 1: DTO/caller cu van dung ten
    // unitCode/vatClassification (enum legacy RATE_*), du lieu that nam
    // o cot moi. Khong dual-write cot cu. ---

    private static final Map<String, String> LEGACY_TO_VAT_CODE = Map.of(
            "RATE_0", "VAT_0", "RATE_5", "VAT_5",
            "RATE_8", "VAT_8", "RATE_10", "VAT_10",
            "KCT", "KCT", "KKKNT", "KKKNT");
    private static final Map<String, String> VAT_CODE_TO_LEGACY = Map.of(
            "VAT_0", "RATE_0", "VAT_5", "RATE_5",
            "VAT_8", "RATE_8", "VAT_10", "RATE_10",
            "KCT", "KCT", "KKKNT", "KKKNT");

    /** Enum legacy (RATE_*) -> vat_classifications.code; ma la giu nguyen hoa. */
    public static String vatCodeFromLegacy(String legacy) {
        if (legacy == null || legacy.isBlank()) {
            return null;
        }
        String normalized = legacy.trim().toUpperCase(Locale.ROOT);
        return LEGACY_TO_VAT_CODE.getOrDefault(normalized, normalized);
    }

    /** vat_classifications.code -> enum legacy cho DTO cu; ma la giu nguyen. */
    public static String legacyFromVatCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        return VAT_CODE_TO_LEGACY.getOrDefault(normalized, normalized);
    }

    public boolean isTemplate() {
        return Boolean.TRUE.equals(initialProduct);
    }

    public String getUnitCode() {
        return baseUomCode;
    }

    public void setUnitCode(String unitCode) {
        this.baseUomCode = unitCode;
    }

    public String getVatClassification() {
        return legacyFromVatCode(vatClassificationCode);
    }

    public void setVatClassification(String vatClassification) {
        this.vatClassificationCode = vatCodeFromLegacy(vatClassification);
    }

    /** Builder tuong thich caller cu: unitCode/vatClassification ghi cot moi. */
    public static class ProductBuilder {
        public ProductBuilder unitCode(String unitCode) {
            this.baseUomCode = unitCode;
            return this;
        }

        public ProductBuilder vatClassification(String vatClassification) {
            this.vatClassificationCode = vatCodeFromLegacy(vatClassification);
            return this;
        }
    }
}
