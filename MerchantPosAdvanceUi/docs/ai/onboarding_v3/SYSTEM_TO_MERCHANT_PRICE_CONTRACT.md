# PosAdvance Product Onboarding V3 : System to Merchant Price Contract

> **Chủ đề:** Hợp đồng và quy tắc ánh xạ giá từ System Base Price sang Merchant Base Price  
> **Phân hệ:** Catalog & Pricing

---

## 1. SO SÁNH HAI MÔ HÌNH BẢNG GIÁ

### 1.1. SystemProductBasePrice (Bảng `catalog_schema.system_product_base_prices`)
- **Phạm vi sở hữu:** Thuộc quyền quản trị toàn hệ thống (Admin / System).
- **Định danh liên kết:** `product_id` chứa UUID của `ProductTemplate`.
- **Mục đích:** Là mức giá bán lẻ khuyến nghị (MSRP) chuẩn hóa của thị trường dành cho mẫu sản phẩm.
- **Tính chất bắt buộc:** Không bắt buộc mọi Template đều phải có System Base Price. Các mẫu chưa có giá sẽ có trạng thái `Chưa có giá mẫu`.
- **Cơ chế kiểm soát phiên bản:** Sử dụng cột `@Version Long version` để phát hiện và ngăn chặn hiện tượng thay đổi giá ngoài ý muốn (Price Race Condition).

### 1.2. MerchantProductBasePrice (Bảng `catalog_schema.merchant_product_base_prices`)
- **Phạm vi sở hữu:** Thuộc quyền sở hữu độc quyền của Merchant (`merchant_id`).
- **Định danh liên kết:** `merchant_product_id` chứa UUID của `MerchantProduct`.
- **Mục đích:** Là giá bán chính thức áp dụng tại các cửa hàng của Merchant khi chưa có cấu hình ngoại lệ (Store Price).
- **Tính độc lập:** Sau khi được khởi tạo, Merchant có toàn quyền chỉnh sửa giá này. **Mọi cập nhật System Base Price trong tương lai từ phía Admin sẽ KHÔNG bao giờ làm thay đổi Merchant Base Price đã sao chép.**

---

## 2. CÁC CHẾ ĐỘ KHỞI TẠO GIÁ (PRICE MODES)

```java
public enum ProductPriceInitializationMode {
    COPY_SYSTEM_PRICE,
    CUSTOM_PRICE
}
```

### 2.1. COPY_SYSTEM_PRICE (Mặc định cho One-Click)
- **Cơ chế:**
  - Sao chép nguyên vẹn `baseSalePrice` và `currencyCode` từ `SystemProductBasePrice` sang `MerchantProductBasePrice`.
  - Thiết lập `pricingMode = MANUAL` và `status = ACTIVE`.
- **Điều kiện hợp lệ:**
  - `ProductTemplate` phải ở trạng thái `PUBLISHED`.
  - `SystemProductBasePrice` phải tồn tại, có status `ACTIVE`, và `baseSalePrice > 0`.
  - Nếu request gửi kèm `expectedSystemPriceVersion`, version này phải khớp chính xác với version hiện tại trong cơ sở dữ liệu.

### 2.2. CUSTOM_PRICE (Chế độ tùy chỉnh)
- **Cơ chế:**
  - Sử dụng mức giá do chính Merchant cung cấp qua giao diện người dùng (`overrides.customSalePrice`).
  - Thiết lập `creationSource = TEMPLATE_EDITED`.
- **Điều kiện hợp lệ:**
  - `customSalePrice` phải được cung cấp và có giá trị lớn hơn 0.
  - Không bắt buộc `SystemProductBasePrice` phải tồn tại.

---

## 3. BẢO VỆ PHÒNG NGỪA XUNG ĐỘT PHIÊN BẢN (PRICE RACE CONDITION)

```mermaid
sequenceDiagram
    autonumber
    actor Merchant
    participant UI as FINPOS Dashboard
    participant API as ProductOnboardingService
    participant DB as PostgreSQL

    Merchant->>UI: Xem Thư viện mẫu (Giá: 29.000đ, Version: 1)
    Admin->>API: Admin cập nhật giá hệ thống lên 35.000đ (Version tăng lên 2)
    Merchant->>UI: Bấm "Sử dụng sản phẩm đã chọn"
    UI->>API: POST /adopt-templates (expectedSystemPriceVersion = 1)
    API->>DB: Đọc SystemProductBasePrice hiện tại
    DB-->>API: Trả về version = 2
    API-->>UI: 409 Conflict (SYSTEM_PRICE_CHANGED: Giá mẫu đã được cập nhật)
    UI-->>Merchant: Thông báo cảnh báo, tải lại giá mới nhất và yêu cầu xác nhận lại
```

