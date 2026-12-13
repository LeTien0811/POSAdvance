# STO-04 — Thay đổi trạng thái Store

## Tiến độ triển khai — 11/12/2026

**🟠 CHANGE_REQUIRED · VERIFY: NOT_RUN**

Có status Store hiện có; DEC-02 mới yêu cầu ngừng toàn bộ hoạt động dưới Group INACTIVE, không cho Store tự vượt đình chỉ cha. Review recovery và giữ hạn chế riêng.

Căn cứ: Codex 03/04_CONTINUATION_[2026-12-11.md](http://2026-12-11.md); chưa kiểm tra source độc lập. Quyết định Owner 11/12 ưu tiên hơn thiết kế cũ nếu mâu thuẫn. [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

**Trạng thái:** thiết kế nghiệp vụ; contract kỹ thuật đề xuất, chưa kiểm chứng source.

## 1. Mục đích nghiệp vụ

Thay đổi trạng thái Store trong Store.

## 2. Ví dụ thực tế

Store inactive chặn actor dù role còn active.

## 3. Luồng hoạt động

1. Kiểm tra quyền và branch
2. lock
3. xác định phụ thuộc
4. update trạng thái theo policy
5. audit

## 4. Business Rules

Inactive Store deny nghiệp vụ; không xóa Context; cascade/desired state cần review. Actor, permission, scope và nhánh thực tế phải hợp lệ; không tin scope client.

## 5. Entity và phụ thuộc

Store, Membership, Merchant, Authorization. Module sở hữu thực hiện ghi, module khác gọi qua API.

## 6. API

PATCH /stores/{id}/status. Route minh họa dưới /api/v1, internal không public. Mutation xác thực, kiểm tra quyền và version.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Request | StoreStatusRequest: status,reason,version |
| Response | StoreDto: storeId,status,version |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Store service điều phối Thay đổi trạng thái Store; repository truy vấn theo ID, status, scope và version; gọi dependencies tại mục 5. Mutation dùng transaction, audit/outbox nếu cần; lock theo thứ tự ổn định, retry idempotent; query filter trước pagination.

## 9. Ngoại lệ và kiểm thử

| Code | HTTP |
| --- | --- |
| STORE_NOT_FOUND | 404 |
| OUT_OF_BRANCH | 403 |
| DEPENDENCY_CONFLICT | 409 |

Test: Store inactive chặn actor dù role còn active. Kiểm tra thêm rollback khi dependency lỗi, actor ngoài nhánh, cạnh tranh và retry với mutation.