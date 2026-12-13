# MEM-10 — Kết thúc và hết hạn công việc

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Có terminate/expire, WORK_ENDED và giữ hạn chế cũ; review Group suspension không kết thúc kỳ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Kết thúc và hết hạn công việc. Phạm vi: Membership.

## 2. Ví dụ thực tế

Hết hạn không renewal giữ row; termination không tạo kỳ mới; retry không duplicate history.

## 3. Luồng hoạt động

1. Kiểm tra quyền hoặc scheduler
2. khóa
3. nếu hết hạn kiểm tra đơn duyệt
4. áp dụng renewal hợp lệ hoặc chuyển INACTIVE, giữ context
5. audit/history
6. tài khoản không có việc bị hạn chế nghiệp vụ.

## 4. Business Rules

Không xóa; không cấp quyền sau end; nghỉ trước nhận công việc mới; không mở khóa khác lý do. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History; Renewal, Authorization fence. Chỉ module sở hữu được ghi Entity.

## 6. API

POST /api/v1/memberships/working/{id}/terminate; internal expireWorking. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | TerminateRequest: reason, version; ExpireCommand: workingId, asOf |
| Output | WorkingEndResponse: workingId, status, endedAt, reason |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Kết thúc và hết hạn công việc; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |
| 409 WORKING_STATE_INVALID | Từ chối an toàn, không ghi dở dang |
| 409 CONCURRENT_MODIFICATION | Từ chối an toàn, không ghi dở dang |

Test chính: Hết hạn không renewal giữ row; termination không tạo kỳ mới; retry không duplicate history. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).