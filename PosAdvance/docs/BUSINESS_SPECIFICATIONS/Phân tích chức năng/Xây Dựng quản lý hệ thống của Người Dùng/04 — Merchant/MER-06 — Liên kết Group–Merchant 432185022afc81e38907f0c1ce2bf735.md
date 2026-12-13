# MER-06 — Liên kết Group–Merchant

## Quyết định hiện hành / delta — 12/12/2026

Group–Merchant binding được tạo từ setup hoặc tạo Merchant trực tiếp dưới Group. Không còn bước bắt buộc bind Merchant gốc qua upgrade, không consent/link tổ chức ngoài V1. Giữ unique active, audit, scope và không reparent tùy tiện.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có Group upgrade binding Merchant gốc và createChildMerchant tạo/bind Merchant mới. DEC-05 thay thế yêu cầu consent độc lập cho Merchant hiện hữu: không triển khai mời/link Merchant ngoài Group trong V1. Phần consent chưa có không còn là thiếu sót V1; review và giới hạn route link cũ, giữ audit/unique active.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Liên kết Group–Merchant trong Merchant.

## 2. Ví dụ thực tế

Tạo Merchant và binding Group cùng transaction; không liên kết Merchant ngoài tổ chức V1.

## 3. Luồng hoạt động

1. Xác minh Setup Wizard hoặc actor có quyền tạo Merchant thuộc Group.
2. Xác định Group hợp lệ và Merchant mới trong cùng luồng tạo.
3. Khóa và kiểm tra lại quan hệ, unique active.
4. Tạo binding cùng transaction tạo Merchant.
5. Audit; rollback nếu thất bại.

## 4. Business Rules

Merchant mới bắt buộc thuộc Group, tối đa một binding active; không tự mở quyền dữ liệu. Không mời/link Merchant ngoài V1, không cần consent upgrade. Thoát/chuyển Group chưa chốt. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

GroupMerchantAssignment, Merchant, Group, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

internal assignmentMerchant; PATCH /groups/{id}/merchant-assignments/{assignmentId}/status; queries by Group/Merchant ID. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | Contract logic: groupId, merchantId mới trong luồng đã xác minh, version nếu cần; không dùng ownerConsentRef để liên kết tổ chức ngoài V1. |
| Response | GroupMerchantAssignmentDto: assignmentId,groupId,merchantId,status |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Merchant service điều phối Liên kết Group–Merchant; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| GROUP_REQUIRED (đề xuất, cần đối chiếu contract) | 409 |
| ASSIGNMENT_CONFLICT | 409 |
| OUT_OF_BRANCH | 403 |

Test: Tạo Merchant và binding Group cùng transaction; không liên kết Merchant ngoài tổ chức V1. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.