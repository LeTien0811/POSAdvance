# Source gap analysis

| Phân loại | Source và hành vi |
|---|---|
| KEEP | MemberContextApiImpl, WorkspaceAccessApiImpl, WorkingContext canonical, GroupStatusService và Renewal/Workflow hiện có. MerchantGroupAssignmentApiImpl.createChildMerchant cho Group hợp lệ. |
| EXTEND | getMe Group session và lựa chọn doanh nghiệp trên Workspace Start. |
| MODIFY | Setup Wizard contact DTO/validation và nullable schema. MerchantOperatorRegistrationService.registerOwner vẫn tạo Merchant trước và gọi MemberWorkingBootstrapApi.initializeMerchantOwner. |
| CREATE | GroupCapabilitySelectionService đọc và ghi lựa chọn riêng per capability, dùng authorization Group hiện có, audit cùng transaction. |
| SUPERSEDED | GroupUpgradeController và MemberWorkingUpgradeApiImpl đại diện nghiệp vụ cũ. Không dùng quy trình đó để thiết kế Wizard mới. |

V5_42 đã tham chiếu store_schema.store. V5_52 dùng ALTER TABLE IF EXISTS cho bảng Store vì checkout chưa có migration tạo bảng canonical đó. Kiểm tra baseline Flyway/Hibernate trên target cô lập vẫn cần thực hiện. AuthorizationFacade và dashboard route policy vẫn dùng snapshot raw Permission cho các màn hình chưa chuyển.
