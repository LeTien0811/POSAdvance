# CAT-07 — Tìm Kiếm Danh Mục

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Tìm danh mục được phép sử dụng hoặc quản trị trong Merchant, bao gồm SYSTEM và Category riêng; Store kế thừa.

**Tác nhân:** merchant_actor, system_product. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

A tìm 'điện tử': thấy SYSTEM Điện tử và bản sao riêng A, không thấy bản sao B.

## 3. Luồng hoạt động

1. Xác minh actor, Merchant context và quyền đọc.
2. Chọn filter q (name/code), source SYSTEM/MERCHANT/all, status, page/size/sort.
3. Query SYSTEM + ownership Merchant chính xác; với picker mặc định ACTIVE, màn hình quản trị có thể xem INACTIVE theo quyền.
4. Filter scope trước count/pagination, sort ổn định; trả DTO và metadata. Không copy/adopt tự động.

## 4. Business Rules

CAT-BR-01/02/05. Group/Merchant đọc theo nhánh; Store chỉ đọc và sử dụng. Picker tạo Product yêu cầu chọn đúng một Category ACTIVE, không tự gán mặc định. Không dùng tên để xác định owner. Không lộ INACTIVE ngoài mục đích/quyền; không xem Category B vì cùng Group. Không lọc tenant sau pagination.

## 5. Entity và phụ thuộc

Category, CategoryMerchantAssignment; Merchant/Store/Group, Authorization.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

GET /merchants/{merchantId}/categories; internal searchAvailableCategories(context,filter).

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | CategorySearchQuery: q?,source?,status?,page?,size?,sort?; mặc định picker ACTIVE. |
| Output | `Page<CategoryDto>` gồm total/page/size; ownerMerchantId chỉ nếu phù hợp. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Query service sử dụng projection, điều kiện scope và trạng thái tại DB, index tìm kiếm/code đề xuất sau review. Không tạo record khi đọc.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** PERMISSION_DENIED/OUT_OF_BRANCH 403; INVALID_REQUEST 400. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** A thấy SYSTEM+A; B ẩn cả count; Store kế thừa; tìm code/name, filter inactive, empty result, page cuối; sort ổn định; caller scope giả bị chặn.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.