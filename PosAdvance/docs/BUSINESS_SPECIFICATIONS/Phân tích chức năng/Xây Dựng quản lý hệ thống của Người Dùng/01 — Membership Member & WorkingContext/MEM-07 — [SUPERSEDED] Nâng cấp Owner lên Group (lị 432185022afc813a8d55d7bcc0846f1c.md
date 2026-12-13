# MEM-07 — [SUPERSEDED] Nâng cấp Owner lên Group (lịch sử)

## Quyết định hiện hành / delta — 12/12/2026

SUPERSEDED đối với onboarding mới: không cần nâng cấp Owner khi tạo Merchant thứ hai vì Group và Owner cấp Group đã tồn tại từ setup. Giữ trang lịch sử; khảo sát caller/legacy dev-test trước quyết định giữ, điều chỉnh hoặc loại bỏ đường upgrade. Không tự chạy migration.

ARCHIVE / SUPERSEDED — toàn bộ luồng, API, DTO và test bên dưới chỉ mô tả thiết kế cũ, không thuộc nghiệp vụ mới. Không triển khai lại từ trang này. Khảo sát caller và dữ liệu dev/test trước quyết định xử lý source legacy; không tự xóa code/migration.

## Tiến độ triển khai — 11/12/2026

**🟢 SOURCE_REPORTED · VERIFY: NOT_RUN**

Group upgrade chuyển Work canonical, ownership; review migration và DEC-05.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; API, DTO, tên lớp và error code đề xuất, chưa kiểm tra source.

## 1. Mục đích nghiệp vụ

Nâng cấp Owner lên Group. Phạm vi: Membership.

## 2. Ví dụ thực tế

Lỗi chuyển ownership rollback; staff không tự nâng quyền.

## 3. Luồng hoạt động

1. Xác minh Owner Merchant
2. khóa identity/organization/roles
3. tạo Group
4. link Merchant
5. kết thúc context owner cũ và tạo context GROUP hoặc chuyển có audit (cần chốt)
6. chuyển ownership role riêng giữ ID
7. commit.

## 4. Business Rules

Group phải có trước Merchant thứ hai; không đổi initial role; scope và permission role cũ giữ nguyên; history đầy đủ. Kiểm tra actor, Permission và nhánh thực tế đối với thao tác quản trị; không tin scope từ client.

## 5. Entity

Member, Context, History, Group, GroupMerchantAssignment, Role. Chỉ module sở hữu được ghi Entity.

## 6. API

POST /api/v1/memberships/workspace/upgrade. Internal không expose REST. Xác thực và kiểm tra quyền trước mutation.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpgradeWorkspaceRequest: groupName, groupCode, merchantId, version |
| Output | UpgradeResponse: groupId, merchantId, workingId, transferredRoleCount |
| Error | ErrorResponse(code,message,traceId,details?) |

## 8. Service và Repository

Membership service điều phối Nâng cấp Owner lên Group; repository đọc/khóa Context, Member hoặc History tùy luồng; gọi các API phụ thuộc nêu mục 5. Mutation và snapshot cùng transaction; optimistic version/identity fence cho thao tác cạnh tranh.

## 9. Ngoại lệ và kiểm thử

| HTTP / code | Kỳ vọng |
| --- | --- |
| 403 OWNER_REQUIRED | Từ chối an toàn, không ghi dở dang |
| 409 GROUP_CONFLICT | Từ chối an toàn, không ghi dở dang |
| 409 ROLE_INVALID | Từ chối an toàn, không ghi dở dang |
| 409 CONCURRENT_MODIFICATION | Từ chối an toàn, không ghi dở dang |

Test chính: Lỗi chuyển ownership rollback; staff không tự nâng quyền. Test bổ sung: actor ngoài nhánh, role không hợp lệ, hai request cạnh tranh và retry (nếu mutation).

## 10. Sequence diagram (Mermaid — thiết kế đề xuất)

```mermaid
sequenceDiagram
actor O as Merchant Owner
participant M as Membership
participant G as Group
participant C as Merchant
participant A as Authorization
O->>M: Upgrade workspace
M->>M: Verify owner and lock identity
M->>G: Create Group
G-->>M: groupId
M->>C: Link existing merchant
M->>A: Transfer custom role ownership
M->>M: Transition owner context and history
M-->>O: Atomic commit and Group context
```