# CAT-05 — Ngưng Hoạt Động Danh Mục

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Ngưng Category mà không ngưng Product; kiểm tra phụ thuộc Single-Category, yêu cầu thay Category cho Product ACTIVE. Khôi phục theo quyền.

**Tác nhân:** merchant_actor (Group/Merchant đúng nhánh), system_actor (SYSTEM). Store chỉ đọc/sử dụng.

## 2. Ví dụ thực tế

Merchant A muốn ngưng Phụ kiện máy tính: 4 Product ACTIVE đang thuộc danh mục này, phải chọn Category thay thế cho cả 4. Product INACTIVE giữ liên kết hiện hành để truy vết; khi kích hoạt lại phải chọn Category hợp lệ. SYSTEM Điện tử còn Product ACTIVE của bất kỳ Merchant nào thì chặn ngưng toàn cục.

## 3. Luồng hoạt động

1. Xác minh actor, permission, scope và Category ownership.
2. Preview Product có assignment hiện hành ACTIVE, phân biệt Product ACTIVE và INACTIVE; Merchant chỉ xem nhánh được phép, System xem thống kê theo quyền.
3. Category riêng: yêu cầu Category thay thế ACTIVE, đúng scope, khác nguồn cho mọi Product ACTIVE phụ thuộc; chọn từng Product hoặc áp dụng chung.
4. Khi confirm, kiểm tra quyền phân loại, revalidate mọi dependency và khóa đồng bộ với gán/thay Category, tạo và kích hoạt Product. Nếu impact đổi, reject/refresh.
5. Chuyển assignment nguồn sang INACTIVE, tạo assignment đích ACTIVE cho Product cần thay; mỗi Product vẫn có đúng một liên kết hiện hành khi commit. Không sửa Product status.
6. Xác minh không còn Product ACTIVE phụ thuộc, đặt Category INACTIVE và audit cùng transaction; nếu một thay thế lỗi rollback tất cả.
7. SYSTEM: nếu còn Product ACTIVE phụ thuộc thì CATEGORY_IN_USE; Merchant xử lý riêng trước, không tự thay xuyên Merchant. Nếu không còn thì ngưng.
8. Kích hoạt lại Category không phục hồi link đã kết thúc hoặc tự kích hoạt Product. Product INACTIVE giữ link hiện hành, phải validate Category trước khi kích hoạt.

## 4. Business Rules

CAT-BR-05/06/09/10/11/12. DEC-CAT-02/04/05 đã duyệt. Không xóa Category, không cascade Product, không gán mới Category INACTIVE. Category riêng INACTIVE vẫn có owner. Link ACTIVE nghĩa là hiện hành, không đồng nghĩa Category hoặc Product ACTIVE. Không cần cập nhật hàng loạt link của Product INACTIVE. Nếu kích hoạt Product, Category phải ACTIVE đúng scope.

## 5. Entity và phụ thuộc

Category, CategoryMerchantAssignment, CategoryProductAssignment; Product Module API/port, Authorization, Merchant.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

GET /categories/{categoryId}/status-impact; PATCH /categories/{categoryId}/status (scope xác minh server, route system/merchant cần review).

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | ImpactQuery: page,size; CategoryStatusRequest: targetStatus, reason?, replacements:[{productId,replacementCategoryId}], expectedVersion?; phải đủ mọi Product ACTIVE cần thay. |
| Output | ImpactPage: activeProductCount,inactiveProductCount,products theo quyền; CategoryStatusResult: categoryId,status,replacedCount. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category service sở hữu cả Category và link; phối hợp Product public contract để kiểm tra status và scope. Khóa đồng bộ với CAT-04/06 và Product create/activate, revalidate trước commit; rollback nếu một replacement lỗi. Không giữ transaction trong lúc người dùng chọn UI. Lock order/batch limit cần source review. Audit before/after và reason.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** CATEGORY_NOT_FOUND 404; PERMISSION_DENIED/OUT_OF_BRANCH 403; CATEGORY_IN_USE/CATEGORY_REQUIRED/CATEGORY_INACTIVE/INVALID_CATEGORY_ASSIGNMENT/CONCURRENT_MODIFICATION 409. Không lộ dữ liệu ngoài scope.

**Acceptance / test cases:** ngưng danh mục rỗng; 4 Product ACTIVE chọn đủ/thiếu replacement; replacement sai scope/INACTIVE; Product INACTIVE giữ link; không kích hoạt Product khi Category INACTIVE; SYSTEM còn Product ACTIVE Merchant B thì block; race create/activate/assign vs retire; rollback toàn bộ; không cascade khi kích hoạt Category.

**Trạng thái kiểm thử:** NOT RUN.