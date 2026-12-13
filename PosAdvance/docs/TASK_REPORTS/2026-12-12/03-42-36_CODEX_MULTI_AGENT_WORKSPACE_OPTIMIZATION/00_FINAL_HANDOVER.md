# PosAdvance Multi-Agent Workspace Optimization

- Task ID 2026-12-12_03-42-36_CODEX_MULTI_AGENT_WORKSPACE_OPTIMIZATION. Agent Codex. Bắt đầu 2026-12-12 03:42:36, kết thúc 2026-12-12 03:47:15, Asia/Ho_Chi_Minh.
- Workspace /home/vance/Documents/PosAdvanceSource/fix. Nhánh main, baseline 74a3c4232b22eb4cf802b86d5c5aedd084a2a715. Git xác nhận PosAdvance và MerchantPosAdvanceUi cùng thuộc Git root này. Tham chiếu [checkpoint backend 06](../../2026-12-10/22-35-31_CODEX_INVITATION_WORKING_CONTINUE/06_FINAL_BACKEND_INTEGRATION_2026-12-11.md) để tách evidence source 11/12 khỏi delta tài liệu 12/12.
- Phạm vi hoàn thành gồm Rules workspace và hai vùng, đặc tả local, mẫu task, handover nhiều phiên và launcher Antigravity trong workspace. Không có agent khác được giao quyền ghi. Chi tiết trong [File changes](01_FILE_CHANGES.md) và [Decisions required](02_DECISIONS_REQUIRED.md).

## Kết quả và bằng chứng

- DOCS_UPDATED / STATIC_REVIEWED. Nguồn chung là AGENTS.md ở Git root. AGENTS.md từng vùng nêu boundary và đường đọc tiếp. GEMINI.md và hai file .antigravityrules cũ là chỉ dẫn tương thích. Các file .agents/rules dùng trigger manual. Prompt từng task chỉ định UC, file/symbol, quyền thực thi, người giữ vùng ghi và evidence.
- Rà nguyên nhân tốn context gồm preflight frontend đòi cả bốn skills và nhiều tài liệu, ba rule backend always-on, GEMINI.md chứa đường dẫn Windows và lặp preflight. Hai AGENTS áp dụng cho một vùng hiện có khoảng 3,6 KB, chưa tính các nguồn đọc theo task. Đây là số đo file, không phải số token nạp thực tế.
- Rà cây export đối chiếu 18 Modular, 144 trang UC riêng, 142 hiện hành, 2 SUPERSEDED. User Management 8/62, nghiệp vụ hệ thống 10/82. Inventory dùng IVT-01–07, Invitation dùng INV-01–07. Không tính trang 00, UC-BCF trong bản lưu hoặc TL-00–03. Bản export giữ nguyên. INDEX/Owner Decision/Changelog phân biệt Group-first onboarding 12/12 với checkpoint cũ.
- [AGENT_CLIENTS.md](../../../AGENT_CLIENTS.md) ghi nguồn chính thức cho cơ chế loading. Antigravity IDE local có package version 1.107.0. Launcher workspace trước đây trỏ vào mvnw.cmd, trong khi alias /usr/local/bin/antigravity-ide trỏ vào đích không có trong workspace. Launcher mới trỏ tới executable hiện có dưới /opt. desktop-file-validate và kiểm tra quyền executable đạt. Chưa mở launcher. Không tìm thấy OpenCode trong PATH, thư mục cài phổ biến, Flatpak hoặc thư mục Apps đã khảo sát. Không có version được xác minh.
- git diff --check, kiểm tra link Markdown nội bộ trong file sửa/tạo, phân loại đường dẫn thay đổi và mã UC đều đạt. Không đổi application source, dữ liệu nghiệp vụ, migrations, cấu hình user/system hoặc package/plugin. Build, test, model run, client loading session, application, SQL và runtime đều NOT RUN. Không commit, push hoặc deploy.

## Bước tiếp

Khi có máy chạy OpenCode, ghi nhận version, model/context thực tế và mở phiên đọc-only để xác nhận entrypoint theo [hướng dẫn client](../../../AGENT_CLIENTS.md). Kiểm tra Antigravity ở thư mục mở dự kiến nếu cần chứng minh loader của chính bản cài.
