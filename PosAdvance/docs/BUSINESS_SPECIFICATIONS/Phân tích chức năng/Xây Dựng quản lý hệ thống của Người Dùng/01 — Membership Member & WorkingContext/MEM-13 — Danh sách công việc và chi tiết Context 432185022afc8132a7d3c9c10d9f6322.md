# MEM-13 — Danh sách công việc và chi tiết Context

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có canonical query/directory; review pagination và caller cũ.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Danh sách công việc và chi tiết Context. Phạm vi: Membership.

## 2. Ví dụ thực tế

Count không rò nhánh; current null nếu chỉ INACTIVE.

## 3. Luồng hoạt động

1. Resolve actor
2. constrain branch
3. filter/paginate
4. trả projection; current context chỉ PENDING/WORKING theo slot, lịch sử riêng.

## 4. Business Rules

Không dùng owner pool để mở quyền dữ liệu; role usage có thể tổng hợp theo phạm vi. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Context, Member; Authorization, Organization. Chỉ module sở hữu được ghi Entity.

## 6. API

GET /api/v1/memberships/working; /working/{id}; internal getWorkingByMemberId/getMemberWorkingContext/getWorkingByRoleId. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | WorkingFilter: scope?, workingSpaceId?, memberId?, roleId?, status?, page,size |
| Output | Page<WorkingContextDto>: items,total,page,size |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Danh sách công việc và chi tiết Context; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |
| 404 WORKING_NOT_FOUND | Từ chối an toàn, không ghi dở dang |
| 400 VALIDATION_ERROR | Từ chối an toàn, không ghi dở dang |

Test chính: Count không rò nhánh; current null nếu chỉ INACTIVE. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).