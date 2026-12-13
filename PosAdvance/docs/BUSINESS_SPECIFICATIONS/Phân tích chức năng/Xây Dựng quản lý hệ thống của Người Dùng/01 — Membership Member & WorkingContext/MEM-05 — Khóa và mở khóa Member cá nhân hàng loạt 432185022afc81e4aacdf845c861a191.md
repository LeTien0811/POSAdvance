# MEM-05 — Khóa và mở khóa Member cá nhân/hàng loạt

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Đã có bulkSetMemberSuspended, mở khóa chỉ MANAGER_SUSPENSION và kỳ/role hợp lệ; DEC-02 bổ sung đình chỉ hiệu lực Group, cần triển khai/review.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Khóa và mở khóa Member cá nhân/hàng loạt. Phạm vi: Membership.

## 2. Ví dụ thực tế

Batch có target ngoài nhánh rollback; hết hạn trong bảo trì không mở lại.

## 3. Luồng hoạt động

1. Xác minh mọi target cùng nhánh và permission
2. chặn request mới
3. đồng bộ transaction đang ghi
4. lock theo thứ tự
5. đổi account status, audit
6. commit; mở lại chỉ target được khóa bởi đợt này và còn đủ điều kiện.

## 4. Business Rules

Không kết thúc WORKING; không mở khóa unrelated; all-or-nothing từng batch; không tự khóa actor nếu làm mất khả năng khôi phục (đề xuất). Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History; Authorization fence, Audit. Chỉ module sở hữu được ghi Entity.

## 6. API

POST /api/v1/memberships/status/inactive; /active (đề xuất dùng cùng batch DTO). Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | MemberStatusRequest: memberIds:List<String>, reason:String, operationId:String, expectedVersions:Map |
| Output | BulkStatusResponse: operationId, changedIds[], status |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Khóa và mở khóa Member cá nhân/hàng loạt; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 403 OUT_OF_BRANCH | Từ chối an toàn, không ghi dở dang |
| 409 MEMBER_STATE_INVALID | Từ chối an toàn, không ghi dở dang |
| 409 CONCURRENT_MODIFICATION | Từ chối an toàn, không ghi dở dang |
| 409 WORKING_EXPIRED | Từ chối an toàn, không ghi dở dang |

Test chính: Batch có target ngoài nhánh rollback; hết hạn trong bảo trì không mở lại. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).