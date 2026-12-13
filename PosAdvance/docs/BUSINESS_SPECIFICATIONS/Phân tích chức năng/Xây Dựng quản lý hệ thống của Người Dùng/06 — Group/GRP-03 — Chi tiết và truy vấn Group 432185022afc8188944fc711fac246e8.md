# GRP-03 — Chi tiết và truy vấn Group

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có GroupProfileController directory/profile và danh sách Merchant hiệu lực theo Group; review actor scope, pagination, Group INACTIVE và khả năng quan sát System Manager theo DEC-01.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Chi tiết và truy vấn Group trong Group.

## 2. Ví dụ thực tế

Store staff không tự nhận Group management.

## 3. Luồng hoạt động

1. Resolve actor
2. kiểm tra quyền xem Group
3. trả projection; internal query scoped

## 4. Business Rules

Group role pool không tự cấp quyền quản trị Group cho Store. Group là nguồn duy nhất của tập Capability; truy vấn cấu hình theo nhánh đã xác minh. Người có quyền quản trị được xem nhu cầu đã chọn, chức năng có hiệu lực/chưa sẵn sàng và hướng dẫn setup phù hợp; UI vận hành nhận View/Action, không dùng projection Group để tự cấp quyền. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Group, GroupMerchantAssignment, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

GET /groups/{id}; internal getGroupById/getGroupByIds. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | groupId:String; ids:String[] |
| Response | GroupDto: groupId,name,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Group service điều phối Chi tiết và truy vấn Group; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| GROUP_NOT_FOUND | 404 |
| PERMISSION_DENIED | 403 |

Test: Store staff không tự nhận Group management. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.