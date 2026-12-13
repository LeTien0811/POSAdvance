# CAT-09 — Lấy Danh mục theo productIds

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Batch query phân loại theo Product để hiển thị danh sách, tránh N+1.

**Tác nhân:** system_product. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

Danh sách 50 Product cần Category hiện hành; trả map một Product ID → một CategoryDto trong cùng scope, không trả danh sách Category cho từng Product.

## 3. Luồng hoạt động

1. Nhận context đã xác minh và productIds từ consumer.
2. Validate list size, format, scope tất cả Product qua public Product contract.
3. Batch đọc assignment hiện hành ACTIVE và metadata Category. Phân biệt Category status và assignment status; Product INACTIVE có thể giữ Category INACTIVE.
4. Trả một DTO duy nhất cho mỗi Product hợp lệ; thiếu hoặc nhiều assignment hiện hành là lỗi invariant cần review/migration, không tự chọn hoặc gán mặc định. ID ngoài scope xử lý an toàn theo policy.
5. Không tạo/sửa link, không dùng current metadata thay snapshot giao dịch.

## 4. Business Rules

CAT-BR-02/05/06/11, DEC-CAT-01/02. Mỗi Product có đúng một Category hiện hành. Trả trạng thái Category riêng; không lọc mất Category INACTIVE của Product INACTIVE khi đọc current theo quyền. Historical reporting dùng snapshot theo thiết kế Order cần review.

## 5. Entity và phụ thuộc

CategoryProductAssignment, Category, CategoryMerchantAssignment; Product public Module API/port, Authorization.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

Internal query getCategoriesByProductIds(context,productIds,viewMode); không expose HTTP mặc định.

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | ProductCategoryBatchQuery: productIds:String[], viewMode? (CURRENT mặc định; lịch sử cần review), batch limit đề xuất. |
| Output | `Map<String,ProductCategoryDto>`: productId,categoryId,code,name,categoryStatus,assignmentStatus; không List trên mỗi Product. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category sở hữu link và directory; bulk query projection theo scope, xác minh Product qua public contract/port, tránh N+1 và import repository chéo. Read-only transaction nếu phù hợp.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** INVALID_REQUEST 400; PERMISSION_DENIED/OUT_OF_BRANCH 403; PRODUCT_NOT_FOUND 404; INVALID_CATEGORY_ASSIGNMENT 409 (missing/multiple current link, cần review source). Không lộ dữ liệu ngoài nhánh.

**Acceptance / test cases:** 50 IDs; rỗng; duplicate read IDs; đúng một DTO/Product; Product INACTIVE với Category INACTIVE vẫn đọc được theo quyền; missing/multiple link lỗi invariant; mixed scope không lộ; không N+1; không mutation.

**Trạng thái kiểm thử:** NOT RUN.