# MerchantPosAdvanceUi frontend

Đọc [AGENTS.md của workspace](../AGENTS.md) nếu chưa có trong context và task hiện tại. Xác minh phiên bản từ `package.json` cùng route, component, service và model trực tiếp liên quan.

- Khi sửa hoặc review UI, đọc các mục áp dụng trong [UI Clean Architecture](.agents/rules/FINPOS-ui-clean-architecture.md) và chọn nguồn theo [bản đồ frontend](.agents/rules/FINPOS-mandatory-reading.md). Dùng cấu hình, token, component và nguồn dữ liệu hiện có.
- Giữ dữ liệu mẫu trong fixture. Không tự bịa endpoint hoặc dùng frontend guard làm nguồn cấp quyền. Giữ ranh giới BFF cookie session, không lưu access/refresh token trong localStorage. Giữ tính đúng đắn của tiền, lỗi và phân trang.
- Chỉ chạy build, test, dev server và visual QA trong phạm vi xác minh đã được cho phép. Dùng [Working Protocol chung](../PosAdvance/.agents/rules/FINPOS-ai-working-protocol.md) khi bàn giao.
