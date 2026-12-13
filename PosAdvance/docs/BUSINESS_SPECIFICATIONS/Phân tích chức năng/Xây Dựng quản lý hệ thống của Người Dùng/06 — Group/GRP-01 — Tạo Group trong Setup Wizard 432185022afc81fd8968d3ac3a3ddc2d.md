# GRP-01 — Tạo Group trong Setup Wizard

## Quyết định hiện hành / delta — 12/12/2026

Thay mục đích/luồng tạo trong upgrade bằng tạo Group ngay từ Setup Wizard đã xác minh, trong transaction khởi tạo tổ chức; Group sở hữu tập Capability duy nhất. Không public tạo Group tùy ý ngoài luồng hợp lệ. Contract cũ cần khảo sát.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Group upgrade đóng projection legacy và chuyển Work canonical, chuyển ownership Role. DEC-05 chốt nâng cấp trong luồng tạo Merchant thứ hai, Merchant gốc đi cùng, Merchant sau tạo trực tiếp cho Group; review orchestration đúng trình tự và migration.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Tạo Group ngay từ Setup Wizard, làm root tổ chức và nguồn duy nhất sở hữu tập Capability.

## 2. Ví dụ thực tế

Setup rollback thì Group không tồn tại dở dang; retry không tạo Group trùng.

## 3. Luồng hoạt động

1. Gọi từ Setup Wizard đã xác minh danh tính và điều kiện tự khởi tạo tổ chức.
2. Xác minh tên Group, Activity và nhu cầu/preset đã xác nhận; ít nhất một chức năng hợp lệ, sẵn sàng.
3. Tạo Group cùng cấu hình Capability. Chức năng chưa hoàn tất setup chưa có hiệu lực.
4. Trả Group cho luồng Membership tạo Merchant/Store, binding, Owner cấp Group và WorkingContext trong cùng transaction; rollback nếu dependency thất bại.

## 4. Business Rules

Không public tạo Group tùy ý. Group tạo trước Merchant đầu tiên; không yêu cầu Merchant có trước. Group sở hữu duy nhất tập Capability, Merchant/Store không có tập bật/tắt riêng. Actor và điều kiện onboarding phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Group, Membership, Merchant, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

internal createGroup. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | Contract logic: tên Group, Activity, nhu cầu/Capability xác nhận, điều kiện sẵn sàng và identity Owner đã xác minh; code/version theo khảo sát. Không bắt buộc merchantId có trước. |
| Response | GroupDto: groupId,groupCode,name,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Group service tạo Group trong Setup Wizard; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| OWNER_REQUIRED | 403 |
| GROUP_CONFLICT | 409 |
| VALIDATION_ERROR | 400 |

Test: Setup rollback thì Group không tồn tại dở dang; retry không tạo Group trùng. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.