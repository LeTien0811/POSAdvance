# CAT-01 — Tạo Danh Mục Hệ Thống

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Tạo định nghĩa SYSTEM Category dùng chung trực tiếp, không cấp ownership cho Merchant.

**Tác nhân:** system_actor. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

System Actor tạo Điện tử, mã SYS_DIEN_TU_00001. Merchant A và B có thể tìm thấy khi ACTIVE, không phát sinh assignment.

## 3. Luồng hoạt động

1. Xác minh actor SYSTEM, permission tạo Category và trạng thái tổ chức/actor.
2. Nhận name, description và code thủ công hoặc yêu cầu sinh mã.
3. Validate dữ liệu, chuẩn hóa code theo quy tắc được duyệt; sinh mã không trùng nếu cần.
4. Tạo ID mới, initialCategory=true, ACTIVE; sourceCategoryId=null.
5. Lưu Category và audit nguyên tử; trả DTO.

## 4. Business Rules

CAT-BR-01/02/07/08. Không nhận initialCategory, owner, status tùy ý từ client; không tạo CategoryMerchantAssignment. Code độc lập với name, bắt buộc prefix SYS_, unique trong SYSTEM, không đổi trong update thông thường; không tự tạo link Product hoặc clone cho Merchant.

## 5. Entity và phụ thuộc

Category; Authorization/CurrentActorContext; code generation hiện hữu nếu phù hợp.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

POST /system/categories

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | CreateSystemCategoryRequest: name:String, description?:String, code?:String; thiếu code = sinh tự động (đề xuất). |
| Output | CategoryDto: categoryId,code,name,description,initialCategory,status,sourceCategoryId?,createdAt,updatedAt. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category command service xác minh actor, validate và tạo record; repository kiểm tra code trong SYSTEM và enforce unique tại DB; sinh mã an toàn cạnh tranh, audit theo chuẩn. Retry idempotent theo contract hiện hữu; cùng key/payload trả kết quả cũ sau kiểm tra quyền, payload khác bị từ chối.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** INVALID_REQUEST 400; PERMISSION_DENIED 403; CATEGORY_CODE_CONFLICT 409. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** Tạo tự động và thủ công; hai request khác key cùng code chỉ một thành công; retry cùng key không tạo thêm; Merchant không thể tạo SYSTEM; không tạo ownership/link; rollback khi audit hoặc ghi lỗi.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.