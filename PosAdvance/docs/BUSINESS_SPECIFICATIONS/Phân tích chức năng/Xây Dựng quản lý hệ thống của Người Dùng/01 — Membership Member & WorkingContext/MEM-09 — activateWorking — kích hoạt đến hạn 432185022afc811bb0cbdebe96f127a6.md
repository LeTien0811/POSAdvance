# MEM-09 — activateWorking — kích hoạt đến hạn

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Scheduler kích hoạt theo ngày địa phương và Group branch; DEC-02 cần đảm bảo không cấp quyền khi Group đình chỉ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

activateWorking — kích hoạt đến hạn. Phạm vi: Membership.

## 2. Ví dụ thực tế

Scheduler chạy muộn vẫn kích hoạt; role inactive không cấp quyền.

## 3. Luồng hoạt động

1. Tìm PENDING start <= ngày địa phương và end > ngày
2. lock
3. kiểm tra điều kiện
4. chuyển WORKING, kích hoạt nếu không bị hạn chế khác
5. history.

## 4. Business Rules

00:00 theo timezone; catch-up, idempotent; không kích hoạt kỳ đã hết hạn. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Context, Member, History; Role, Organization. Chỉ module sở hữu được ghi Entity.

## 6. API

internal activateWorking / scheduler. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | ActivationCommand: workingId, asOf:Instant |
| Output | ActivationResult: workingId, status, activatedAt, reason? |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối activateWorking — kích hoạt đến hạn; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 409 ROLE_INVALID | Từ chối an toàn, không ghi dở dang |
| 409 WORKING_CONFLICT | Từ chối an toàn, không ghi dở dang |
| 409 ACCOUNT_RESTRICTED | Từ chối an toàn, không ghi dở dang |

Test chính: Scheduler chạy muộn vẫn kích hoạt; role inactive không cấp quyền. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).