# File changes

| Vùng | File/symbol và thay đổi |
|---|---|
| Merchant | CreateMerchantRequest, Merchant, MerchantWriteApiImpl.createMerchant cho phép thiếu địa chỉ tại create. |
| Store | StoreCreateRequest, Store, StoreWriteApiImpl.create giữ validate khi tạo Store thường và cho phép thiếu trường liên hệ trong bootstrap. |
| Membership | MerchantSessionResponse.UserInfoDto và MemberOnboardingService.currentSession bỏ Role JWT khỏi payload hiển thị. |
| Group | CapabilitySelectionRequest, GroupCapabilitySelectionController, GroupCapabilitySelectionService lưu nhu cầu per capability, audit, quyền Group và Action UI. |
| Test source | GroupCapabilitySelectionServiceTest kiểm tra deny cross-Group và deny khi thiếu grant ghi. |
| Migration | V5_52__onboarding_optional_contact_and_capability_selection.sql mở nullable và thêm hai bảng. |
| Frontend | auth.service.ts, auth.guard.ts, app.routes.ts, workspace-start.page.ts và group-capability-selection.component.ts nối Group session, bỏ guard Role cũ và dùng Action cho chỉnh nhu cầu. |
| Wizard UI | create-store.component.ts/html và setup-merchant-profile-wizard.component.ts đồng bộ trường tùy chọn. |
| Docs | INTEGRATION_CHECKLIST.md, bộ báo cáo này và hai task file Local AI. |
