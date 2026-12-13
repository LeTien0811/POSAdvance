# File changes

- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/authorization/internal/service/BusinessRoleManagementService.java`: `create, update, copyTemplate, changeStatus, requireDelegationPolicy`.
- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/iam/internal/InvitationIdentityProviderImpl.java`: `currentVerified`.
- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/membership/internal/service/onboarding/MemberOnboardingService.java`: `currentSession`.
- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/membership/internal/service/role/MemberRoleWriteApiImpl.java`: `assign, revokeActiveRole`.
- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/group/api/GroupQueryApi.java`: `findByIds`.
- **REFACTOR** `/home/vance/Documents/PosAdvanceSource/fix/PosAdvance/posadvance-platform/src/main/java/com/posadvance/platform/group/internal/service/GroupQueryApiImpl.java`: `findByIds`.

- **KEEP / VERIFY:** toàn bộ source khác trong `evidence/source-files.txt`; không khẳng định đã kiểm chứng từng file.
- **CREATE:** bộ 9 báo cáo và bằng chứng trong thư mục task; không tạo Entity, migration hay production service mới.
- **REPLACE / REMOVE:** không thực hiện; cần lộ trình migration và caller. Git nhận nhiều file source là untracked, số lượng được tính theo filesystem.
- Thay đổi Notion: nối thêm một mục PKG-02-03-04 ở cuối tracker, giữ các mục cũ.
