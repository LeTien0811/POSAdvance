# File changes

## Tạo mới

| File từ Git root | Lý do |
|---|---|
| AGENTS.md | Entry point chung và invariant an toàn, phân quyền ghi, task-scoped loading. |
| GEMINI.md | Chỉ dẫn tương thích tại root cho client nhận GEMINI.md. |
| MerchantPosAdvanceUi/AGENTS.md | Rules phạm vi frontend ngắn, dùng cùng entrypoint với các client. |
| PosAdvance/docs/AGENT_CLIENTS.md | Cơ chế loading theo tài liệu chính thức, phiên bản đã quan sát và giới hạn xác minh. |
| PosAdvance/docs/TASK_SPECIFICATION.md | Mẫu task và checkpoint chuyển phiên cho GPT-OSS 20B. |
| Ba file trong thư mục report này | Bàn giao, thay đổi và các mục chưa xác minh. |

## Cập nhật

| File hoặc nhóm | Lý do |
|---|---|
| PosAdvance/AGENTS.md | Giữ đường vào backend, tách chuẩn báo cáo sang protocol chung. |
| Hai GEMINI.md trong PosAdvance và MerchantPosAdvanceUi | Bỏ preflight lặp và đường dẫn cũ, tiếp tục tương thích bằng con trỏ. |
| PosAdvance/.agents/rules/FINPOS-ai-working-protocol.md | Chuẩn chung cho execution autonomy, completion và báo cáo. |
| PosAdvance/.agents/rules/FINPOS-coding-standards.md và FINPOS-mandatory-reading.md | Chọn đọc theo scope, giữ hard constraints và test guard. Ghi nhận runner và architecture test lịch sử vắng trong snapshot. |
| MerchantPosAdvanceUi/.agents/rules/FINPOS-mandatory-reading.md và FINPOS-ui-clean-architecture.md | Chọn nguồn/skill theo loại task, hợp nhất quy tắc frontend. |
| MerchantPosAdvanceUi/.antigravityrules/GEMINI.md và angular_coding_guidelines.md | Bỏ hai bộ hướng dẫn chạy song song, giữ đường dẫn chuyển tiếp. |
| MerchantPosAdvanceUi/.agents/skills/finpos-angular-primeng21/SKILL.md, finpos-dashboard-visual-qa/SKILL.md và finpos-financial-dashboard-ux/SKILL.md | Sửa hướng dẫn standalone lặp, log ví dụ, giới hạn QA theo quyền và bảng quyền cứng trái View/Action. |
| PosAdvance/docs/BUSINESS_SPECIFICATIONS/INDEX.md, OWNER_DECISIONS.md và CHANGELOG.md | Dẫn theo cây thật, chỉ rõ quyết định hiện hành và bằng chứng lịch sử. |
| antigravity-ide.desktop | Dùng executable Antigravity có trên host, mở Git root workspace. Cấu hình này phụ thuộc đường dẫn local hiện tại. |

17 cập nhật và 5 file dẫn đường/tài liệu mới, cộng 3 file report. Không xóa file.

## Giữ nguyên

- Toàn bộ các trang export Notion và các report lịch sử.
- Backend/frontend application source, migration source, manifests, lockfile dependencies và dữ liệu. Giữ skill design, skills-lock.json và cấu hình IDE khác trong workspace.
- Cấu hình hệ thống và người dùng của Codex, Antigravity, OpenCode, Ollama. Không thêm provider, plugin, package hoặc cấu hình OpenCode tự động nạp Rules.
