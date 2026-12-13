# Use Case coverage

| UC | Evidence |
|---|---|
| MEM-01 | EXTEND. MemberOnboardingService.currentSession và AuthService đồng bộ Group session, WORKING_PENDING và user profile. |
| MEM-06, GRP-01 | MODIFY một phần. Contact form/DTO/schema được cập nhật. Tạo Group, bootstrap Role và WorkingContext Group trong wizard vẫn cần tích hợp. |
| MER-01, MER-05/06, STO-01 | KEEP createChildMerchant và StoreCreationEvidence. EXTEND liên hệ tùy chọn khi bootstrap. Binding cho Group-first wizard còn thiếu. |
| MEM-07, AUTH-07 | SUPERSEDED. Đã khảo sát GroupUpgradeController, GroupUpgradeApiImpl và không tìm thấy caller frontend. |
| GRP-05 | CREATE lựa chọn nhu cầu và audit. Chưa nối readiness module và hiệu lực. |
| GRP-06 | PENDING_IMPLEMENTATION. Service selection chỉ thay đổi lựa chọn. Tắt nghiệp vụ cần kiểm tra nghĩa vụ và serialize với command module. |
| AUTH-10, COM-01/06 | KEEP authorization canonical và fencing. Lựa chọn Group dùng lockAndAuthorize cùng transaction và kiểm tra identity/branch. |
| AUTH-11 | EXTEND một View cho Group capability selection. Projection View/Action cho các module kinh doanh và chặn command theo readiness còn thiếu. |
