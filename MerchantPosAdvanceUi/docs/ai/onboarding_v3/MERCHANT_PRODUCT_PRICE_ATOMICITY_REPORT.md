# PosAdvance Product Onboarding V3 : Merchant Product & Price Atomicity Report

> **Chủ đề:** Báo cáo tính nguyên tử (Atomicity) khi tạo đồng thời MerchantProduct và MerchantProductBasePrice  
> **Cơ chế:** Local Transaction qua Spring Boot & PostgreSQL DataSource chung

---

## 1. KHẢO SÁT KIẾN TRÚC THỰC TẾ

Trước khi triển khai V3, nhóm kỹ thuật đã thực hiện kiểm tra sâu hạ tầng cơ sở dữ liệu:

1. **DataSource & Schema:**
   - Cả hai bảng `catalog_schema.merchant_products` và `catalog_schema.merchant_product_base_prices` đều thuộc schema `catalog_schema` trên cùng một cơ sở dữ liệu PostgreSQL.
   - Ứng dụng Spring Boot Modular Monolith (`posadvance-platform`) sử dụng một `PlatformTransactionManager` (`JpaTransactionManager`) duy nhất để quản trị các kết nối tới PostgreSQL DataSource này.
2. **Kết luận về Transaction Boundary:**
   - Catalog và Pricing **KHÔNG** bị phân tách thành 2 Microservices tách biệt hay 2 cơ sở dữ liệu vật lý khác nhau.
   - Do đó, tính nguyên tử hoàn toàn có thể được đảm bảo an toàn tuyệt đối thông qua cơ chế **Local Database Transaction (ACID)** chuẩn của Spring Framework bằng annotation `@Transactional(rollbackFor = Exception.class)`.
   - **Tuyệt đối không cần đến Distributed Sagas, 2PC, hay Kafka Events** cho tác vụ này (tránh làm tăng độ trễ và độ phức tạp không đáng có).

---

## 2. NGUYÊN TẮC ALL-OR-NOTHING

Trong phương thức `ProductOnboardingService.adoptTemplates(...)`:

```java
@Transactional(rollbackFor = Exception.class)
public AdoptTemplatesResponse adoptTemplates(AdoptTemplatesRequest request, String headerIdempotencyKey) {
    // 1. Phân giải & kiểm tra Idempotency
    // 2. Validate toàn bộ danh sách Template & Category
    // 3. Batch resolve System Base Prices & kiểm tra Price Version
    // 4. Lặp tạo MerchantProduct + MerchantProductBasePrice
    // 5. Cập nhật MerchantProductOnboarding
    // 6. Lưu Idempotency Key
}
```

### Các kịch bản Rollback tự động:

| Tình huống xảy ra | Hành vi của Transaction | Trạng thái cơ sở dữ liệu |
| :--- | :--- | :--- |
| **Sản phẩm thứ K trong batch bị trùng SKU** | Bắn `BusinessException(409 CONFLICT)` | Toàn bộ các sản phẩm từ `1` đến `K-1` và các giá đã insert đều bị rollback 100%. Không có sản phẩm nào được lưu. |
| **Giá hệ thống của Template bị thay đổi version giữa chừng** | Bắn `BusinessException(409 SYSTEM_PRICE_CHANGED)` | Rollback toàn bộ. Merchant được yêu cầu tải lại preview và xác nhận lại giá mới. |
| **Lỗi hệ thống / timeout cơ sở dữ liệu** | RuntimeException được kích hoạt | Hibernate và PostgreSQL thực hiện rollback transaction ở mức cơ sở dữ liệu. |
| **Idempotency Key đã tồn tại với payload khác** | Bắn `BusinessException(409 CONFLICT)` ngay ở đầu hàm | Dừng xử lý trước khi thực hiện bất kỳ câu lệnh INSERT nào. |

---

## 3. KIỂM THỬ XÁC MINH NGUYÊN TỬ (TEST EVIDENCE)

Trong suite kiểm thử `ProductOnboardingServiceTest.java`:
- Test `testAdoptTemplates_PriceVersionChanged`: Xác minh khi có version conflict ở bước resolve giá, `merchantProductRepository.save` và `merchantProductBasePriceRepository.save` không bao giờ được commit (được kiểm chứng qua `verify(never()).save(...)`).
- Test `testAdoptTemplates_AlreadyAdopted`: Xác minh việc chặn tạo trùng lặp trước khi bắt đầu transaction nghiệp vụ.
- Test `testAdoptTemplates_DuplicateInBatch`: Xác minh phát hiện trùng lặp trong nội bộ batch request và hủy bỏ toàn bộ.

