# COM-01 — Xác định nhánh quản lý

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có OrganizationBranch resolver và active binding Group/Merchant/Store. DEC-02 yêu cầu toàn bộ nhánh dừng khi Group INACTIVE; phải rà mọi entry point, trạng thái hiệu lực và recovery theo DEC-01.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** nghiệp vụ theo thảo luận; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Xác định nhánh quản lý trong Common.

## 2. Ví dụ thực tế

Merchant B không duyệt A1; Store A1 không quản lý A2; Group A có quyền phù hợp quản lý descendants.

## 3. Luồng hoạt động

1. Resolve actor từ trusted context
2. validate target thực
3. nếu STORE thì đúng store; MERCHANT thì đúng merchant hoặc store trực thuộc; GROUP thì đúng group hoặc descendants
4. kiểm tra active links và action permission

## 4. Business Rules

Không managerMemberId; không chỉ so GroupId với Merchant actor; self access và business-resource policy riêng.

## 5. Entity và phụ thuộc

Membership, Authorization, MerchantStoreAssignment, GroupMerchantAssignment, Group, Merchant, Store. Chỉ module sở hữu được ghi dữ liệu.

## 6. API

internal canManageWorkspace/resolveOrganizationBranch. Route minh họa dưới /api/v1; internal không public.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | BranchCheckRequest: actorWorkingId,targetScope,targetWorkingSpaceId,actionCode |
| Output | BranchDecision: allowed,reason,groupId?,merchantId?,storeId? |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Common service điều phối Xác định nhánh quản lý; repository đọc/khóa theo ID, owner, scope, status và version; gọi API module phụ thuộc ở mục 5. Mutation/audit/history theo transaction; query filter trước count/pagination; retry idempotent.

## 9. Ngoại lệ và kiểm thử

| Error code | HTTP |
| --- | --- |
| OUT_OF_BRANCH | 403 |
| PERMISSION_DENIED | 403 |
| DEPENDENCY_UNAVAILABLE | 503 |

Test: Merchant B không duyệt A1; Store A1 không quản lý A2; Group A có quyền phù hợp quản lý descendants. Bổ sung kiểm tra actor ngoài nhánh, dependency failure, cạnh tranh và rollback khi có mutation.