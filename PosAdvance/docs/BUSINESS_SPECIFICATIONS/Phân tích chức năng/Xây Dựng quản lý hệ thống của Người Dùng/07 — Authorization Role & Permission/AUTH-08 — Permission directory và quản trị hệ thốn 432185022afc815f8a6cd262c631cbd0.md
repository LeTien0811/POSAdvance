# AUTH-08 — Permission directory và quản trị hệ thống

## Quyết định hiện hành / delta — 12/12/2026

DTO directory cũ có permissionId/permissionCode không dùng nguyên trạng cho UI quản trị Role nghiệp vụ: hiển thị tên/mô tả quyền trong phạm vi được quản lý, không hiển thị code/id; UI vận hành chỉ View/Action. Tham chiếu lựa chọn là đề xuất kỹ thuật cần khảo sát; giữ quyền quản trị hệ thống chuyên biệt và kiểm tra backend, không thay RBAC.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có permission directory/API nền; chưa có bằng chứng đầy đủ về seed, permission scope và System Manager. DEC-01 yêu cầu System Manager quan sát bán hàng Group và thực hiện đình chỉ/khôi phục qua quyền hệ thống chuyên biệt; cần triển khai/review mapping, không nhập quyền SYSTEM vào Role Pool nghiệp vụ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Permission directory và quản trị hệ thống trong Authorization.

## 2. Ví dụ thực tế

Business Owner không tạo permission; scope không hợp lệ bị chặn.

## 3. Luồng hoạt động

1. Kiểm tra actor type
2. lọc permission theo scope/quyền xem/cấp
3. Với quản trị Role nghiệp vụ, trả danh mục được phép quản lý chỉ gồm tên/mô tả và tham chiếu lựa chọn cần thiết không tiết lộ code/id nội bộ (cơ chế tham chiếu cần khảo sát). System mutation theo SystemAdmin riêng và audit.

## 4. Business Rules

Business actor không tạo Permission hệ thống. UI vận hành chỉ nhận View/Action; quản trị Role không hiển thị code/id Permission. Backend xác minh quyền cấp, scope và lựa chọn; không dùng tên hiển thị làm khóa. Thay đổi status Permission có thể ảnh hưởng nhiều Role, cần kiểm tra mọi Member chịu tác động và quy tắc INACTIVE đối với thay đổi có kế hoạch; khóa khẩn cấp không trì hoãn. Không tự sửa links.

## 5. Entity và phụ thuộc

Permission, RolePermissionAssignment, SystemAdmin. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

GET /permissions; /permissions/{id}; internal getPermissionByIds; system create/update/status. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | PermissionFilter: scope?,status?,keyword?,page,size; SystemPermissionCommand: code,name,scope,status,version |
| Output | Directory nghiệp vụ: tên, mô tả quyền được phép quản lý, tham chiếu lựa chọn không lộ code/id (contract kỹ thuật cần khảo sát), total/page/size. Contract SystemAdmin nội bộ tách riêng. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Permission directory và quản trị hệ thống; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| PERMISSION_DENIED | 403 |
| PERMISSION_NOT_FOUND | 404 |
| PERMISSION_IN_USE | 409 |

Test: Business Owner không tạo permission; scope không hợp lệ bị chặn. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.