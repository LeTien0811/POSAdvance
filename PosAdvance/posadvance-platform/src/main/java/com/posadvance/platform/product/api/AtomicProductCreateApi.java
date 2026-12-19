package com.posadvance.platform.product.api;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.VatClassification;

import java.math.BigDecimal;

/**
 * Tạo Product nguyên tử (DEC-07/DEC-ORD-01): Product + đúng một Category + giá khởi
 * tạo + phân loại VAT trong cùng transaction. Merchant lấy từ
 * WorkingContext đã xác minh, không nhận merchantId từ client.
 * SKU/barcode tùy chọn, duy nhất theo Merchant nếu có; base UOM cố định
 * tại thời điểm tạo. Category SYSTEM đang ACTIVE gán trực tiếp được,
 * không bắt buộc adopt.
 */
public interface AtomicProductCreateApi {

    record Command(
            String name,
            String description,
            String sku,
            String barcode,
            String unitCode,
            String categoryId,
            boolean trackInventory,
            VatClassification vatClassification,
            BigDecimal initialPrice,
            PriceTaxBasis priceTaxBasis,
            String currencyCode,
            ProductKind productKind,
            ProductType productType,
            String sourceProductId) {

        /** Constructor tương thích cho caller cũ chưa truyền productKind. */
        public Command(
                String name, String description, String sku, String barcode, String unitCode,
                String categoryId, boolean trackInventory, VatClassification vatClassification,
                BigDecimal initialPrice, PriceTaxBasis priceTaxBasis, String currencyCode) {
            this(name, description, sku, barcode, unitCode, categoryId, trackInventory,
                    vatClassification, initialPrice, priceTaxBasis, currencyCode, null, null, null);
        }

        /** Constructor tuong thich caller da truyen productKind, chua co productType. */
        public Command(
                String name, String description, String sku, String barcode, String unitCode,
                String categoryId, boolean trackInventory, VatClassification vatClassification,
                BigDecimal initialPrice, PriceTaxBasis priceTaxBasis, String currencyCode,
                ProductKind productKind) {
            this(name, description, sku, barcode, unitCode, categoryId, trackInventory,
                    vatClassification, initialPrice, priceTaxBasis, currencyCode, productKind, null, null);
        }

        /** Constructor tuong thich caller da truyen productType, chua co sourceProductId. */
        public Command(
                String name, String description, String sku, String barcode, String unitCode,
                String categoryId, boolean trackInventory, VatClassification vatClassification,
                BigDecimal initialPrice, PriceTaxBasis priceTaxBasis, String currencyCode,
                ProductKind productKind, ProductType productType) {
            this(name, description, sku, barcode, unitCode, categoryId, trackInventory,
                    vatClassification, initialPrice, priceTaxBasis, currencyCode, productKind,
                    productType, null);
        }
    }

    record Result(String productId, String categoryId, String status) {
    }

    Result create(Command command);

    /**
     * Copy-on-customize: sao chép Product được chọn (kèm Category hiện hành
     * và VAT) thành Product riêng của Merchant; Product nguồn giữ nguyên,
     * initialProduct trỏ về nguồn để truy vết. Giá khởi tạo bắt buộc khai
     * báo tường minh, không tự sao chép giá của tenant khác.
     */
    Result copyOnCustomize(String sourceProductId, BigDecimal initialPrice,
                           PriceTaxBasis priceTaxBasis, String currencyCode);
}
