# GRP-04 — Thay đổi trạng thái Group

## Quyết định Owner bổ sung — 11/12/2026

APPROVED DEC-01/02: Group Owner tự đình chỉ thì Group Owner hoặc System Manager đủ quyền được khôi phục. System Manager đình chỉ thì chỉ System Manager có thẩm quyền được khôi phục, Owner không được gỡ. Toàn bộ cây Merchant/Store và Member thuộc nhánh ngừng hoạt động/truy cập. Cần lưu provenance đình chỉ, lý do, audit; recovery chuyên biệt không bỏ qua hạn chế độc lập. Test bắt buộc: Owner không gỡ đình chỉ hệ thống kể cả qua caller khác; kiểm tra cạnh tranh status và mutation. Endpoint chưa triển khai theo báo cáo 04; CHANGE_REQUIRED / NOT_RUN. Quyết định này thay phần còn mở bên dưới.

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Báo cáo 04 xác nhận chưa có endpoint đổi trạng thái Group. DEC-01 APPROVED: Group Owner và System Manager có quyền vô hiệu hóa/khôi phục; System Manager quan sát bán hàng và đình chỉ nếu không chính xác/gian lận. DEC-02 APPROVED: toàn bộ Merchant/Store trực thuộc ngừng hoạt động, Member thuộc nhánh tạm đình chỉ truy cập. Cần triển khai endpoint, audit/lý do, fence/revocation, chặn tất cả thao tác và đường khôi phục chuyên biệt. Không tự suy ra bulk sửa trạng thái riêng; cần giữ hạn chế độc lập. Quyền Owner gỡ đình chỉ do System Manager là chi tiết cần làm rõ để không bypass kiểm soát.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Thay đổi trạng thái Group trong Group.

## 2. Ví dụ thực tế

Inactive Group không cấp quyền quản trị Group; policy child cần chốt.

## 3. Luồng hoạt động

1. Xác minh cấp quản trị
2. lock
3. kiểm tra phụ thuộc
4. áp dụng policy
5. audit

## 4. Business Rules

Không xóa Group có dữ liệu; cascade và khôi phục cần review. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Group, Merchant, Membership, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

PATCH /groups/{id}/status. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | GroupStatusRequest: status,reason,version |
| Response | GroupDto: groupId,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Group service điều phối Thay đổi trạng thái Group; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| GROUP_NOT_FOUND | 404 |
| DEPENDENCY_CONFLICT | 409 |
| PERMISSION_DENIED | 403 |

Test: Inactive Group không cấp quyền quản trị Group; policy child cần chốt. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.