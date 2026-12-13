# MEM-12 — Cập nhật thời gian làm việc

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có luồng cập nhật thời hạn theo báo cáo 03; thiếu bằng chứng cụ thể và review history/timezone.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Cập nhật thời gian làm việc. Phạm vi: Membership.

## 2. Ví dụ thực tế

Không kéo dài trực tiếp bằng API quản trị; sửa sai cần audit.

## 3. Luồng hoạt động

1. Kiểm tra trường hợp sửa sai hợp lệ và quyền
2. lock
3. validate ngày
4. ghi snapshot
5. cập nhật.

## 4. Business Rules

Không dùng để lách renewal đã chốt; chính sách sửa sai kỳ đang chạy cần review; gia hạn tạo kỳ mới. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Context, History; Renewal. Chỉ module sở hữu được ghi Entity.

## 6. API

internal updateTimeWorking. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpdateWorkingTimeCommand: workingId, workingStart?, workingEnd?, reason, version |
| Output | WorkingContextDto |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Cập nhật thời gian làm việc; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 400 TERM_INVALID | Từ chối an toàn, không ghi dở dang |
| 409 RENEWAL_REQUIRED | Từ chối an toàn, không ghi dở dang |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |

Test chính: Không kéo dài trực tiếp bằng API quản trị; sửa sai cần audit. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).