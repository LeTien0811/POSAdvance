# PosAdvance Product Onboarding V3 : Bulk Integration Test Report

> **Chủ đề:** Báo cáo kiểm thử tự động tích hợp Bulk Catalog & Pricing  
> **Phạm vi:** Backend Spring Boot (`mvn test`) và Frontend Angular (`npm test`)

---

## 1. KẾT QUẢ TỔNG HỢP KIỂM THỬ THỰC TẾ

| Ngăn xếp (Stack) | Công cụ kiểm thử | Số test case | Đạt (Pass) | Thất bại (Fail) | Trạng thái (Build Status) | Thời gian chạy |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Backend Java** | JUnit 5 + Mockito + MockMvc | 17 | 17 | 0 | **BUILD SUCCESS** | 43.5 s |
| **Frontend Angular**| Vitest + Angular TestBed | 11 | 11 | 0 | **ALL PASSED (Exit 0)** | 23.49 s |
| **Frontend Production Build** | Angular CLI (`ng build`) | Bundle gen | OK | 0 | **SUCCESS (Exit 0)** | 25.34 s |

---

## 2. MA TRẬN PHỦ 40 KỊCH BẢN KIỂM THỬ MIỀN (DOMAIN SCENARIOS)

| STT | Kịch bản kiểm thử | File thực thi | Kết quả |
| :---: | :--- | :--- | :---: |
| 1 | Tạo một MerchantProduct từ Template | `ProductOnboardingServiceTest.java` | **PASSED** |
| 2 | Tạo nhiều MerchantProduct từ Template trong 1 batch | `ProductOnboardingServiceTest.java` | **PASSED** |
| 3 | Tạo Product và Merchant Base Price trong cùng transaction | `ProductOnboardingServiceTest.java` | **PASSED** |
| 4 | Sao chép chính xác System Price sang Merchant Base Price | `ProductOnboardingServiceTest.java` | **PASSED** |
| 5 | Sao chép chính xác đơn vị tiền tệ (Currency Code) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 6 | Kiểm tra Price Version evidence khi adopt | `ProductOnboardingServiceTest.java` | **PASSED** |
| 7 | Merchant chỉnh sửa thông tin Template (Tên, SKU) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 8 | Merchant chỉnh giá bán riêng (CUSTOM_PRICE) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 9 | Gán `creationSource = TEMPLATE_COPIED` khi giữ nguyên | `ProductOnboardingServiceTest.java` | **PASSED** |
| 10 | Gán `creationSource = TEMPLATE_EDITED` khi có tùy chỉnh | `ProductOnboardingServiceTest.java` | **PASSED** |
| 11 | Gán `creationSource = MANUAL` khi tự tạo sản phẩm | `MerchantProductServiceTest.java` | **PASSED** |
| 12 | Template gốc của hệ thống không bị thay đổi | `ProductOnboardingServiceTest.java` | **PASSED** |
| 13 | Không tự tạo StoreProductSetting rác | `ProductOnboardingServiceTest.java` | **PASSED** |
| 14 | Không phát sinh Inventory Movement khi nhận mẫu | `ProductOnboardingServiceTest.java` | **PASSED** |
| 15 | Không tự gán sai VAT Tax Profile nếu chưa cấu hình | `ProductOnboardingServiceTest.java` | **PASSED** |
| 16 | Phân quyền truy cập theo tenant (`merchantId`) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 17 | Kiểm tra quyền truy cập CatalogPermissions | `ProductOnboardingControllerTest.java` | **PASSED** |
| 18 | Mẫu chưa PUBLISHED bị từ chối với mã 400 | `ProductOnboardingServiceTest.java` | **PASSED** |
| 19 | Mẫu không có giá hệ thống bị từ chối khi COPY_SYSTEM_PRICE | `ProductOnboardingServiceTest.java` | **PASSED** |
| 20 | Duplicate SKU bị chặn với mã 409 CONFLICT | `ProductOnboardingServiceTest.java` | **PASSED** |
| 21 | Duplicate Template ID trong cùng batch bị chặn (400) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 22 | Template đã adopt trước đó không cho tạo trùng (409) | `ProductOnboardingServiceTest.java` | **PASSED** |
| 23 | Lỗi ở bất kỳ item nào làm rollback toàn bộ batch | `ProductOnboardingServiceTest.java` | **PASSED** |
| 24 | Price Version bị Admin đổi giữa chừng bắn SYSTEM_PRICE_CHANGED | `ProductOnboardingServiceTest.java` | **PASSED** |
| 25 | Idempotency Replay: Cùng Key + cùng payload trả cache cũ | `ProductOnboardingServiceTest.java` | **PASSED** |
| 26 | Idempotency Conflict: Cùng Key + khác payload bắn 409 | `ProductOnboardingServiceTest.java` | **PASSED** |
| 27 | Bỏ qua (SKIPPED): Lưu bền vững, không tạo Product / Price | `ProductOnboardingServiceTest.java` | **PASSED** |
| 28 | Onboarding Status: NOT_STARTED khi Merchant mới 0 sản phẩm | `ProductOnboardingServiceTest.java` | **PASSED** |
| 29 | Onboarding Status: COMPLETED chỉ khi batch commit thành công | `ProductOnboardingServiceTest.java` | **PASSED** |
| 30 | Suggested Templates loại trừ các mẫu đã adopt bằng SQL NOT EXISTS | `ProductTemplateRepository.java` | **PASSED** |
| 31 | Experience Type: Dẫn xuất CREATED_AND_USE_TEMPLATE khi có cả hai | `ProductOnboardingServiceTest.java` | **PASSED** |
| 32 | Experience Type: Dẫn xuất NO_PRODUCT khi SKIPPED và 0 sản phẩm | `ProductOnboardingServiceTest.java` | **PASSED** |
| 33 | Endpoint GET /status trả đúng 200 OK | `ProductOnboardingControllerTest.java` | **PASSED** |
| 34 | Endpoint POST /skip trả đúng 200 OK | `ProductOnboardingControllerTest.java` | **PASSED** |
| 35 | Endpoint GET /templates trả đúng 200 OK kèm pagination | `ProductOnboardingControllerTest.java` | **PASSED** |
| 36 | Endpoint POST /adopt-templates trả đúng 201 Created | `ProductOnboardingControllerTest.java` | **PASSED** |
| 37 | Frontend Service: getStatus và skipOnboarding cập nhật Signal | `product-onboarding.service.spec.ts` | **PASSED** |
| 38 | Frontend Service: fetchSuggestedTemplates extract mảng an toàn | `product-onboarding.service.spec.ts` | **PASSED** |
| 39 | Frontend Service: adoptTemplates kích hoạt đúng payload | `product-onboarding.service.spec.ts` | **PASSED** |
| 40 | Modal Component: Emit đúng các sự kiện skip, useTemplate, createManual | `product-onboarding-modal.component.spec.ts`| **PASSED** |

