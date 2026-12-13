# Mapping dữ liệu và migration — kế hoạch, chưa thực thi

| Nguồn hiện có | Đích logic | Trở ngại / xử lý |
| --- | --- | --- |
| `membership_schema.membership` subject, status, version, profile | Member | Kiểm tra identity/issuer, trùng subject, status và timestamp trước map. |
| `member_merchant_assignment` memberId, merchantId, scope/type/status, firstActivatedAt/endedAt/version | MemberWorkingContext MERCHANT hoặc STORE | STORE qua Merchant có thể là parent, không được nhân thành hai công việc; cần provenance và tổ chức thực tế. |
| `store_membership_assignment` memberId/storeId/sourceDomain/merchantAssignmentId/status | MemberWorkingContext STORE | Xác minh native vs merchant, binding và hồ sơ lịch sử; không tự suy nguồn. |
| `group_member_assignment` groupId/memberId/scope/status | MemberWorkingContext GROUP | Xác minh group active, role owner hợp lệ và unique WORKING xuyên 3 nguồn. |
| `membership_roles_assignment` memberId/workAssignmentId/domain/roleId/status/revision | WorkingContext.roleId / history | Phát hiện nhiều role active, link mồ côi/sai assignment; snapshot lịch sử không thể suy permission đã có. |
| `work_terms` assignmentId/domain/revision/start/end/timeZone | WorkingContext kỳ tương ứng | Kiểm tra timezone, overlap, quyền cũ, semantics gia hạn mới; không tự tạo kỳ từ revision sai. |
| `business_roles`, `merchant_roles_assignment` | Role + ownerScope/ownerId | Thiếu Group owner và provenance nơi tạo; initial SYSTEM phải tách, kiểm tra xung đột code. |
| `permissions`, `role_permissions_assignment` | Permission / RolePermissionAssignment | BUSINESS vs GROUP, trạng thái, scope null; không tự backfill quyền. |
| `merchant_group_assignments` | GroupMerchantAssignment | Hiện unique merchant_id và consent metadata, thiếu status; cần history và unique ACTIVE sau khi chốt. |
| `merchant_store_assignments` | MerchantStoreAssignment | Kiểm tra duplicate ACTIVE, FK/index và dữ liệu bị thiếu trước unique partial index. |
| Role audit, assignment cũ | MemberWorkingHistory / role audit | Không thể bịa before/after hoặc actor; giữ nguyên lịch sử gốc và đánh dấu thiếu evidence. |

Cần thống kê identity trùng, nhiều WORKING/PENDING, thiếu role/term/timezone, overlaps, invalid binding và permission scope trước migration. Không có migration source mới; không sửa V cũ. Cần kế hoạch staging, kiểm tra reconciliation, unique partial index tại DB, rollback bằng backup được phê duyệt; không xóa bảng cũ cho tới khi mọi reader/writer cutover. Không có số lượng dữ liệu thực tế vì DB không kết nối.
