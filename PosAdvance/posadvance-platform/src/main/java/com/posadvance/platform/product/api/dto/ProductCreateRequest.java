package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Tao Product Chuoi Kinh Doanh (Dot 3B Commit 2c). Truong cu giu
 * nguyen cho FE hien huu; truong moi: baseUomCode (alias unitCode,
 * SYSTEM hoac merchant_units cua dung Chuoi, toi da 32), 
 * vatClassificationCode (vat_classifications.code, alias enum legacy
 * vatClassification), anh ba trang thai imageAction ATTACH/KEEP/
 * REMOVE + imagePublicId (secureUrl client gui chi de hien thi, 
 * Backend luu URL tu MediaAssetApi). initialPrice tuy chon: khong
 * khai thi chua cau hinh gia (PRICE_NOT_CONFIGURED o Dot 4), khong
 * bia gia 0; khai thi phai > 0 va tao gia khoi tao cung transaction.
 * Khong nhan merchantId/storeId tu client.
 */
public record ProductCreateRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 64) String sku,
        @Size(max = 64) String barcode,
        @Size(max = 32) String unitCode,
        String categoryId,
        Boolean trackInventory,
        VatClassification vatClassification,
        BigDecimal initialPrice,
        PriceTaxBasis priceTaxBasis,
        @Size(min = 3, max = 3) String currencyCode,
        ProductKind productKind,
        ProductType productType,
        @Size(max = 32) String baseUomCode,
        @Size(max = 32) String vatClassificationCode,
        String imageAction,
        String imagePublicId,
        String imageSecureUrl,
        @Size(max = 500) String reason,
        String inventoryTrackingMode, String pickingPolicy, @Size(max = 64) String turnoverActivityCode) {

    public ProductCreateRequest(String name, String description, String sku, String barcode,
            String unitCode, String categoryId, Boolean trackInventory,
            VatClassification vatClassification, BigDecimal initialPrice, PriceTaxBasis priceTaxBasis,
            String currencyCode, ProductKind productKind, ProductType productType,
            String baseUomCode, String vatClassificationCode, String imageAction,
            String imagePublicId, String imageSecureUrl, String reason) {
        this(name, description, sku, barcode, unitCode, categoryId, trackInventory, vatClassification,
                initialPrice, priceTaxBasis, currencyCode, productKind, productType, baseUomCode,
                vatClassificationCode, imageAction, imagePublicId, imageSecureUrl, reason, null, null, null);
    }

    /** Constructor tuong thich caller/FE cu. */
    public ProductCreateRequest(String name, String description, String sku, String barcode,
            String unitCode, String categoryId, Boolean trackInventory,
            VatClassification vatClassification, BigDecimal initialPrice,
            PriceTaxBasis priceTaxBasis, String currencyCode, ProductKind productKind,
            ProductType productType) {
        this(name, description, sku, barcode, unitCode, categoryId, trackInventory,
                vatClassification, initialPrice, priceTaxBasis, currencyCode, productKind,
                productType, null, null, null, null, null, null, null, null, null);
    }
}
