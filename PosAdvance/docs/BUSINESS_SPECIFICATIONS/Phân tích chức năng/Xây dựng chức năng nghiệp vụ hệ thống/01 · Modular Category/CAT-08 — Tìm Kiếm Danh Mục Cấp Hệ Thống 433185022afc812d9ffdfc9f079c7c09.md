# CAT-08 — Tìm Kiếm Danh Mục Cấp Hệ Thống

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Tra cứu directory Category gốc để System Actor quản lý, không trộn catalog riêng của Merchant.

**Tác nhân:** system_actor. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

System tìm mã SYS_DIEN_TU_00001 để chỉnh sửa hoặc xem trạng thái.

## 3. Luồng hoạt động

1. Xác minh actor SYSTEM và permission đọc directory.
2. Validate q, status, pagination, sort.
3. Query initialCategory=true, filter theo name/code/status trước count; không join owner như danh mục riêng.
4. Trả danh sách hoặc chi tiết theo ID khi hợp lệ.

## 4. Business Rules

CAT-BR-01/02. SYSTEM Actor không mặc nhiên đọc toàn bộ catalog riêng của Merchant bằng UC này. Merchant/Group/Store sử dụng CAT-07; chỉ System Actor có quyền quản trị SYSTEM Category.

## 5. Entity và phụ thuộc

Category; Authorization.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

GET /system/categories; GET /system/categories/{categoryId}

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | CategorySearchQuery: q?,status?,page?,size?,sort?; detail path categoryId. |
| Output | `Page<CategoryDto>` hoặc CategoryDto. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category query service projection scope SYSTEM; sort ổn định, limit size; không mutation hay tạo assignment.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** PERMISSION_DENIED 403; CATEGORY_NOT_FOUND 404; INVALID_REQUEST 400. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** Chỉ SYSTEM, kể cả tên trùng custom; filter ACTIVE/INACTIVE; actor Merchant bị chặn; chi tiết ID custom không lộ; count đúng.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.