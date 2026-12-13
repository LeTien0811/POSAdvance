# MEM-04 — Xem chi tiết và truy vấn Member

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Đã bổ sung detail/directory theo scope/branch, tìm tên/email/ID; review caller quản trị.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Xem chi tiết và truy vấn Member. Phạm vi: Membership.

## 2. Ví dụ thực tế

Merchant B không đọc Store A1; self xem được hồ sơ.

## 3. Luồng hoạt động

1. Kiểm tra self hoặc permission
2. lọc branch trước đọc và count
3. trả projection tối thiểu.

## 4. Business Rules

Không tiết lộ hồ sơ của nhánh khác; internal API có caller contract. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context; Authorization, Organization. Chỉ module sở hữu được ghi Entity.

## 6. API

GET /api/v1/memberships/{memberId}; internal getMemberById/getMemberByIds. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | memberId:String hoặc ids:List<String> |
| Output | MemberDetail / List<MemberSummary>: memberId, name, email (theo quyền), status |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Xem chi tiết và truy vấn Member; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 404 MEMBER_NOT_FOUND | Từ chối an toàn, không ghi dở dang |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |
| 403 PERMISSION_DENIED | Từ chối an toàn, không ghi dở dang |

Test chính: Merchant B không đọc Store A1; self xem được hồ sơ. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).