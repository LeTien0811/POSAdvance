# AUTH-05 — Thống kê tác động và chuẩn bị thay Role

## Tiến độ triển khai — 11/12/2026

**🟡 PARTIAL / REVIEW_REQUIRED · VERIFY: NOT_RUN**

Có MemberRoleImpactApiImpl tracking Work, invitation/draft/renewal và legacy chưa đối soát, bổ sung Group Invitation; review đủ dependency và hành vi hồ sơ đã ký.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md) và các checkpoint Core trước đó; chưa kiểm tra source độc lập. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Thống kê tác động và chuẩn bị thay Role trong Authorization.

## 2. Ví dụ thực tế

Merchant A chỉ thấy impact A; Group thấy cả A/B.

## 3. Luồng hoạt động

1. Kiểm tra role owner và actor scope
2. Membership thống kê context hiệu lực, invitation và renewal
3. lọc theo phạm vi
4. validate replacement cho từng target
5. trả danh sách/count phù hợp

## 4. Business Rules

Không lộ count ngoài nhánh; cấp owner đủ quyền mới thấy toàn bộ impact. Kế hoạch bảo trì do doanh nghiệp chọn; thay đổi quyền/phạm vi có kế hoạch phải xét mọi Member chịu ảnh hưởng, yêu cầu INACTIVE trước thực hiện và kiểm tra lại trong mutation. Không trì hoãn khóa khẩn cấp.

## 5. Entity và phụ thuộc

Role, Membership Context, Invitation, Renewal, Organization. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

GET /roles/{id}/usage; POST /roles/{id}/replacement/validate. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | ReplacementRequest: replacementRoleId,scope?,workingSpaceId? |
| Output | RoleUsageSummary: countsByScope,countsByWorkspace,workingCount,pendingCount,invitationCount,renewalCount; replacementValid:Boolean |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Authorization service điều phối Thống kê tác động và chuẩn bị thay Role; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| ROLE_INVALID | 409 |
| OUT_OF_BRANCH | 403 |
| PERMISSION_DENIED | 403 |

Test: Merchant A chỉ thấy impact A; Group thấy cả A/B. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.