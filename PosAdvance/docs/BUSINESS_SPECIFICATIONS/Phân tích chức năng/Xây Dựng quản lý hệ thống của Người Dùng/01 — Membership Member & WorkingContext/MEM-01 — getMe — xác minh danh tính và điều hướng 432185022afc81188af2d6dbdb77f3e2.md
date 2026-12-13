# MEM-01 — getMe — xác minh danh tính và điều hướng

## Quyết định hiện hành / delta — 12/12/2026

Giữ xác minh danh tính và routing hiện hữu; thêm routing Group từ onboarding, Overview, tự chọn duy nhất Merchant/Store hợp lệ, không ép Store cho quản trị Group. UI vận hành nhận View/Action từ backend, không danh sách Permission. Không tự tạo Member trong getMe.

Quy tắc hiện hành nằm trực tiếp trong các mục nghiệp vụ bên dưới. Trang 00 chỉ là bản lưu truy vết, không phải tài liệu bắt buộc đọc kèm. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có canonical getMe và verified identity; review routing/session Group và legacy caller.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

getMe — xác minh danh tính và điều hướng. Phạm vi: Membership.

## 2. Ví dụ thực tế

Member mới chưa có lời mời nhận SETUP; đã hết hạn nhận NO_CURRENT_WORK; token còn hạn nhưng khóa vẫn bị chặn.

## 3. Luồng hoạt động

1. JWT hợp lệ
2. kiểm tra subject còn tồn tại và email verified
3. tìm Member
4. đọc context hiện hành, kiểm tra ngày/role/tổ chức
5. trả workspace hoặc pending/restricted; Group Owner từ setup có quyền chọn nhánh hợp lệ. Tự chọn Merchant/Store duy nhất hợp lệ; nhiều lựa chọn thì cho chọn; quản trị Group không bắt chọn Store. Vào Overview và lấy View/Action đã phân giải từ backend
6. nếu không có context, đọc lịch sử gần nhất và lời mời theo email
7. trả onboarding/setup nếu đủ điều kiện.

## 4. Business Rules

Không tự tạo Member; không cấp quyền khi PENDING, hết hạn hoặc bị khóa; ưu tiên hạn chế độc lập lịch sử. UI vận hành không nhận danh sách Permission; View/Action dựa trên Capability Group, readiness, quyền và scope. Chức năng gần nhất chỉ nhớ 20–30 phút, không phải TTL authorization; revalidate khi đổi workspace hoặc bị từ chối quyền. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History; Keycloak, Invitation, Authorization. Chỉ module sở hữu được ghi Entity.

## 6. API

GET /api/v1/memberships/me. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | Không có body; JWT subject, issuer |
| Output | getMeResponse: memberId?, accountStatus?, workingContext?, pendingInvitations[], reason, nextAction |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối getMe — xác minh danh tính và điều hướng; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 401 AUTH_INVALID | Từ chối an toàn, không ghi dở dang |
| 403 EMAIL_NOT_VERIFIED | Từ chối an toàn, không ghi dở dang |
| 503 IDENTITY_UNAVAILABLE | Từ chối an toàn, không ghi dở dang |

Test chính: Member mới chưa có lời mời nhận SETUP; đã hết hạn nhận NO_CURRENT_WORK; token còn hạn nhưng khóa vẫn bị chặn. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
actor U as Dashboard
participant M as Membership
participant K as Keycloak
participant A as Authorization
participant I as Invitation
U->>M: getMe(JWT)
M->>K: Verify subject and email
K-->>M: Verified identity
M->>M: Find Member and current context
alt Working context exists
M->>A: Validate term, status, role and branch
A-->>M: Allowed or restricted
else No current context
M->>M: Read latest work history
M->>I: Find pending by verified email
I-->>M: Pending invitations
end
M-->>U: MeResponse and nextAction
```