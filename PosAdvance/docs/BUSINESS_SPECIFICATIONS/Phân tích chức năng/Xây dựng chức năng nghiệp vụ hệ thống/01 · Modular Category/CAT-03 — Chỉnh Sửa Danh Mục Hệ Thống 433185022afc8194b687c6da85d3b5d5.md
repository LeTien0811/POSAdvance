# CAT-03 — Chỉnh Sửa Danh Mục Hệ Thống

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Cập nhật metadata của Category gốc SYSTEM do nhân viên hệ thống có thẩm quyền quản lý.

**Tác nhân:** system_actor. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

System đổi mô tả Điện tử; các Merchant tham chiếu bản gốc thấy metadata mới, các bản sao riêng giữ nguyên.

## 3. Luồng hoạt động

1. Xác minh actor SYSTEM và quyền cập nhật.
2. Tải Category nguồn, xác nhận initialCategory=true và trạng thái cho phép sửa theo policy.
3. Validate metadata và kiểm tra version/lock; từ chối thay code trong update thông thường.
4. Cập nhật name/description; không thay ID, code, initialCategory, owner hoặc status qua luồng này.
5. Audit before/after; trả DTO.

## 4. Business Rules

CAT-BR-02/07/08. Không sửa bản sao Merchant; code bất biến trong update thông thường; chính sách sửa Category INACTIVE cần review. Không ghi đè snapshot lịch sử. Merchant tùy chỉnh phải CAT-04.

## 5. Entity và phụ thuộc

Category; Authorization; Product/Order chỉ chịu ảnh hưởng hiển thị live hợp lệ, không mutation.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

PATCH /system/categories/{categoryId}

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpdateCategoryRequest: name?,description?,expectedVersion?; không có code. |
| Output | CategoryDto. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category command service khóa hoặc optimistic check bản ghi; repository scope SYSTEM; audit metadata. Không gọi Product để cascade chỉnh sửa.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** CATEGORY_NOT_FOUND 404; PERMISSION_DENIED 403; CATEGORY_IMMUTABLE 409; CATEGORY_CODE_CONFLICT 409; CONCURRENT_MODIFICATION 409. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** System sửa SYSTEM; Merchant bị chặn; bản sao không đồng bộ; ID và code không đổi, request sửa code bị từ chối; update concurrent không mất dữ liệu; không thay trạng thái hoặc ownership bằng DTO.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.