# MEM-08 — joinWorking — tiếp nhận công việc

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Accept cả GROUP/MERCHANT/STORE gọi joinWorking và History; review atomicity, một slot PENDING/WORKING.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

joinWorking — tiếp nhận công việc. Phạm vi: Membership.

## 2. Ví dụ thực tế

Accept tương lai PENDING; accept đồng thời chỉ một thành công.

## 3. Luồng hoạt động

1. Khóa identity
2. kiểm tra slot và thời hạn
3. xác minh role/nhánh
4. tạo PENDING nếu chưa đến ngày; nếu đúng hạn kích hoạt có điều kiện
5. ghi snapshot create.

## 4. Business Rules

Một WORKING; đề xuất không nhận thêm PENDING khi còn slot. OWNER/STORE không hợp lệ; không tự mở khóa khác lý do. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History; Invitation/Renewal/Setup, Authorization, Organization. Chỉ module sở hữu được ghi Entity.

## 6. API

internal joinWorking. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | JoinWorkingCommand: memberId, scope, workingSpaceId, roleId, memberType, workingStart, workingEnd?, timezone, sourceId |
| Output | WorkingContextDto: workingId, scope, workingSpaceId, roleId, status, workingStart, workingEnd |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối joinWorking — tiếp nhận công việc; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 409 WORKING_CONFLICT | Từ chối an toàn, không ghi dở dang |
| 409 ROLE_INVALID | Từ chối an toàn, không ghi dở dang |
| 400 TERM_INVALID | Từ chối an toàn, không ghi dở dang |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |

Test chính: Accept tương lai PENDING; accept đồng thời chỉ một thành công. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).