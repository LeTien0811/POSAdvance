# MEM-02 — Tạo Member

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có tạo Member trong onboarding/accept; review trường hợp tạo độc lập.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Tạo Member. Phạm vi: Membership.

## 2. Ví dụ thực tế

Hai accept cùng subject không tạo trùng; rollback khi context thất bại.

## 3. Luồng hoạt động

1. Xác minh identity
2. khóa subject
3. tìm theo UUID
4. tạo nếu chưa tồn tại trong accept/setup transaction
5. trả ID.

## 4. Business Rules

Không public tùy ý; unique subject; không lấy email từ body làm bằng chứng. Setup cơ bản cần tên và email xác thực; phone tùy chọn. CCCD/thuế/ngân hàng chỉ bổ sung tại chức năng cần, không yêu cầu đồng loạt hoặc mặc định lưu vào Member. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member; Keycloak; Invitation/Setup. Chỉ module sở hữu được ghi Entity.

## 6. API

internal createMember. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | verifiedSubject:String, verifiedEmail:String, fullName:String (bắt buộc với setup cơ bản), phone:String? |
| Output | MemberSummary: memberId, fullName, email, status |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Tạo Member; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 409 MEMBER_EXISTS | Từ chối an toàn, không ghi dở dang |
| 403 EMAIL_NOT_VERIFIED | Từ chối an toàn, không ghi dở dang |
| 503 IDENTITY_UNAVAILABLE | Từ chối an toàn, không ghi dở dang |

Test chính: Hai accept cùng subject không tạo trùng; rollback khi context thất bại. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).