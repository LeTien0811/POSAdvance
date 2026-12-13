# PosAdvance Product Onboarding V3 : State Model Report

> **Chủ đề:** Mô hình trạng thái tiến trình Onboarding và Chế độ trải nghiệm người dùng  
> **Phiên bản:** V3.0.0

---

## 1. PHÂN BIỆT 3 KHÁI NIỆM TRẠNG THÁI CỐT LÕI

| Khái niệm | Kiểu dữ liệu / Enum | Phạm vi áp dụng | Nguồn sự thật (Source of Truth) |
| :--- | :--- | :--- | :--- |
| **Onboarding Status** | `ProductOnboardingStatus` | Merchant | Bảng `merchant_product_onboarding` |
| **Experience Type** | `ProductExperienceType` | Merchant View Mode | Dẫn xuất động (Computed) dựa trên dữ liệu sản phẩm thực tế |
| **Creation Source** | `MerchantProductCreationSource` | Từng MerchantProduct | Cột `creation_source` trên bảng `merchant_products` |

---

## 2. PRODUCT EXPERIENCE TYPE (5 TRẠNG THÁI)

```java
public enum ProductExperienceType {
    SETUP_PRODUCT,
    CREATED_PRODUCT,
    EDITED_PRODUCT,
    NO_PRODUCT,
    CREATED_AND_USE_TEMPLATE
}
```

### Chi tiết các trạng thái:

1. **`SETUP_PRODUCT`:**
   - **Định nghĩa:** Merchant mới, chưa có bất kỳ sản phẩm nào và chưa hoàn tất hoặc bỏ qua quy trình onboarding ban đầu.
   - **Hành vi UI:** Tự động mở `ProductOnboardingModalComponent` khi Merchant truy cập trang quản lý sản phẩm.
2. **`NO_PRODUCT`:**
   - **Định nghĩa:** Merchant đã chủ động chọn **"Bỏ qua, tôi sẽ thiết lập sau"** và hiện tại chưa có sản phẩm nào trong cửa hàng.
   - **Hành vi UI:** Không bao giờ tự động bật lại Modal Onboarding khi reload/refresh trang. Hiển thị Empty State với lời mời tùy ý tạo sản phẩm hoặc dùng mẫu bất kỳ lúc nào.
3. **`CREATED_PRODUCT`:**
   - **Định nghĩa:** Merchant đã có sản phẩm thuộc một trong hai nhóm: toàn bộ là sản phẩm tự tạo (Manual) hoặc toàn bộ là sản phẩm nhận nguyên mẫu (Template Copied).
   - **Hành vi UI:** Hiển thị danh sách sản phẩm quản trị thông thường.
4. **`EDITED_PRODUCT`:**
   - **Định nghĩa:** Merchant có các sản phẩm được hình thành từ mẫu nhưng đã qua tùy chỉnh thuộc tính hoặc giá bán (`TEMPLATE_EDITED`).
5. **`CREATED_AND_USE_TEMPLATE`:**
   - **Định nghĩa:** Merchant vừa có sản phẩm tự tạo thủ công, vừa nhận thêm các mẫu sản phẩm gợi ý từ hệ thống.
   - **Hành vi UI:** Cho phép quản lý song song danh mục sản phẩm hiện có và khám phá thêm các mẫu hệ thống còn lại chưa dùng.

---

## 3. NGUYÊN TẮC DẪN XUẤT ĐỘNG (DYNAMIC DERIVATION)

> **Nguyên tắc bất biến:** Không bao giờ dùng `ProductExperienceType` được lưu cứng làm nguồn sự thật để kết luận có sản phẩm hay không. Backend phải tự động tính toán `effectiveExperience` dựa trên các câu truy vấn thực tế:
> - `countByMerchantId(merchantId)`
> - `countByMerchantIdAndSourceTemplateIdIsNull(merchantId)` (Số sản phẩm thủ công)
> - `countByMerchantIdAndSourceTemplateIdIsNotNull(merchantId)` (Số sản phẩm từ mẫu)

Quy tắc tính toán:
- Nếu `total == 0` và status là `SKIPPED`: Luôn là `NO_PRODUCT`.
- Nếu `total == 0` và status là `NOT_STARTED`: Luôn là `SETUP_PRODUCT`.
- Nếu `total > 0` và cả `manual > 0` lẫn `adopted > 0`: Luôn là `CREATED_AND_USE_TEMPLATE`.
- Nếu `total > 0`: Là `CREATED_PRODUCT`.

