# File changes

- **REFACTOR** `authorization/internal/service/BusinessRoleManagementService.java`: `create`, `updateBusinessRole`, `copyRole`, `permissionSetChanged`, `requireIndependentMerchant`; bỏ guard delegation, copy permission bất biến, hạn chế Merchant độc lập, bổ sung mã bảo vệ. Phụ thuộc Merchant API / RbacPolicy / role audit.
- **REFACTOR** `authorization/internal/service/BusinessRoleQueryApiImpl.java`: `isProtectedRoleCode` chặn Group Owner và admin khỏi luồng role thông thường.
- **REFACTOR** `merchant/api/merchant/MerchantQueryApi.java`, `merchant/internal/service/MerchantQueryApiImpl.java`: `findGroupId` qua MerchantGroupAssignmentRepository; thay đổi constructor và contract liên module.
- **CREATE** `membership/internal/entity/MemberWorkingContext.java`, `MemberWorkingHistory.java`: entity staging, snapshot tổ chức và version; không có writer.
- **CREATE** `membership/internal/repository/working/MemberWorkingContextRepository.java`, `MemberWorkingHistoryRepository.java`: read và lock, không expose save.
- **CREATE** `posadvance-platform/src/main/resources/db/migration/V5_32__member_working_foundation.sql`: tables, partial unique, checks, indexes và trigger. Chưa thực thi.
- **CREATE** `posadvance-platform/src/test/java/com/posadvance/platform/authorization/internal/service/RbacScopeDelegationTest.java`: test source chưa chạy.
- **CREATE** `sql/pre_cutover_diagnostics.sql`, 3 báo cáo và `evidence/source-sha256.txt` trong task. Không sửa báo cáo cũ.

Các đường dẫn `authorization/`, `merchant/`, `membership/` ở trên tương đối với `posadvance-platform/src/main/java/com/posadvance/platform/`. Git ghi nhận nhiều file untracked; không suy file mới từ git status.
