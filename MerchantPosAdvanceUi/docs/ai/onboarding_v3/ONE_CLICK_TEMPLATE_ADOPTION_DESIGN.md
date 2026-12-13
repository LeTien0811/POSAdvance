# PosAdvance Product Onboarding V3 : One-Click Template Adoption Design

> **Tài liệu:** Thiết kế chi tiết tính năng Nhận mẫu sản phẩm một chạm (One-Click Template Adoption)  
> **Áp dụng:** Phân hệ Catalog & Pricing PosAdvance

---

## 1. MỤC TIÊU VÀ TRIẾT LÝ THIẾT KẾ

- **Một chạm thực sự (True One-Click):** Khi người dùng chọn N sản phẩm từ thư viện và nhấn nút xác nhận, toàn bộ N sản phẩm và N bảng giá cơ sở tương ứng được tạo lập ngay lập tức mà không ép buộc người dùng phải đi qua bất kỳ form chỉnh sửa nào nếu họ muốn dùng nguyên mẫu.
- **Tùy chỉnh linh hoạt (Optional Customization):** Với người dùng muốn thay đổi giá bán hoặc tinh chỉnh SKU/tên sản phẩm trước khi tạo, hệ thống cung cấp chế độ chuyển đổi trực quan "Tùy chỉnh trước khi tạo" ngay trên bảng danh sách.
- **Không tạo dữ liệu rác:** Nếu một mẫu chưa được cấu hình giá hệ thống, hệ thống cảnh báo rõ ràng `Chưa có giá mẫu` và không cho phép tham gia luồng khởi tạo giá tự động trừ khi người dùng tự nhập giá tùy chỉnh.

---

## 2. QUY TRÌNH NGƯỜI DÙNG (USER FLOW)

```mermaid
flowchart TD
    A["Merchant mở màn hình Sản phẩm"] --> B{"Kiểm tra Onboarding Status"}
    B -- "NOT_STARTED hoặc IN_PROGRESS" --> C["Hiển thị Modal: Bắt đầu kinh doanh cùng PosAdvance"]
    B -- "SKIPPED hoặc COMPLETED" --> D["Hiển thị Danh sách sản phẩm của Merchant"]
    
    C --> C1["Hành động: Dùng sản phẩm mẫu"]
    C --> C2["Hành động: Tự tạo sản phẩm"]
    C --> C3["Hành động: Bỏ qua, tôi sẽ thiết lập sau"]

    C3 --> E["POST /product-onboarding/skip -> Lưu SKIPPED bền vững"]
    C2 --> F["Mở Modal tạo sản phẩm thủ công (MANUAL)"]
    
    C1 --> G["Mở Thư viện mẫu sản phẩm hệ thống"]
    D --> G1["Nút 'Dùng mẫu hệ thống' trên Header / Empty State"] --> G

    G --> H["Xem danh sách mẫu + Giá mẫu đã định dạng VND"]
    H --> I["Chọn nhiều mẫu qua Checkbox"]
    I --> J{"Người dùng muốn chỉnh sửa?"}
    
    J -- "Không (Một chạm mặc định)" --> K["Nhấn 'Sử dụng N sản phẩm đã chọn'"]
    J -- "Có" --> L["Bật 'Tùy chỉnh trước khi tạo' -> Nhập giá / SKU"] --> K

    K --> M["POST /product-onboarding/adopt-templates"]
    M --> N{"Backend kiểm tra tính hợp lệ"}
    N -- "Thành công (All-or-Nothing)" --> O["Tạo MerchantProduct + MerchantProductBasePrice"]
    O --> P["Cập nhật Status = COMPLETED, Refresh danh sách sản phẩm"]
    N -- "Xung đột version / lỗi dữ liệu" --> Q["Rollback toàn bộ batch, thông báo lỗi rõ ràng"]
```

---

## 3. THIẾT KẾ DỮ LIỆU ĐẦU VÀO VÀ ĐẦU RA

### 3.1. Request API (`POST /api/v1/catalog/product-onboarding/adopt-templates`)

```json
{
  "idempotencyKey": "adopt-1730248800000-xyz789",
  "items": [
    {
      "clientItemId": "item-1-1730248800000",
      "templateId": "tpl-coffee-salt-uuid",
      "expectedSystemPriceVersion": 1,
      "priceMode": "COPY_SYSTEM_PRICE",
      "overrides": null
    },
    {
      "clientItemId": "item-2-1730248800000",
      "templateId": "tpl-bread-pork-uuid",
      "expectedSystemPriceVersion": 2,
      "priceMode": "CUSTOM_PRICE",
      "overrides": {
        "name": "Bánh mì đặc biệt",
        "sku": "BM-SPECIAL-01",
        "customSalePrice": 35000
      }
    }
  ]
}
```

### 3.2. Response API (201 Created)

```json
{
  "success": true,
  "message": "Khởi tạo thành công 2 sản phẩm và giá bán tương ứng.",
  "data": {
    "createdCount": 2,
    "priceInitializedCount": 2,
    "onboardingStatus": "COMPLETED",
    "experienceType": "CREATED_PRODUCT",
    "products": [
      {
        "clientItemId": "item-1-1730248800000",
        "merchantProductId": "prd-84a1-uuid",
        "sourceTemplateId": "tpl-coffee-salt-uuid",
        "name": "Cà phê muối",
        "sku": "CFE-01",
        "creationSource": "TEMPLATE_COPIED",
        "priceInitialized": true,
        "baseSalePrice": 29000,
        "currencyCode": "VND",
        "readiness": "REQUIRES_VALIDATION"
      },
      {
        "clientItemId": "item-2-1730248800000",
        "merchantProductId": "prd-92c4-uuid",
        "sourceTemplateId": "tpl-bread-pork-uuid",
        "name": "Bánh mì đặc biệt",
        "sku": "BM-SPECIAL-01",
        "creationSource": "TEMPLATE_EDITED",
        "priceInitialized": true,
        "baseSalePrice": 35000,
        "currencyCode": "VND",
        "readiness": "REQUIRES_VALIDATION"
      }
    ]
  }
}
```

