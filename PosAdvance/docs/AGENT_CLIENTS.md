# Nạp Rules trong workspace PosAdvance

Mở Git root `fix/` nếu làm hai vùng. Nếu chỉ làm backend hoặc frontend, đặt thư mục làm việc vào vùng tương ứng hoặc ghi rõ [AGENTS.md workspace](../../AGENTS.md) và AGENTS.md vùng trong task. Cả hai thư mục thuộc cùng Git root. Chỉ workspace này áp dụng các đường dẫn trong tài liệu.

| Client | Cơ chế và cách dùng |
|---|---|
| Codex | [Project instructions](https://developers.openai.com/codex/guides/agents-md/) mô tả AGENTS.md theo đường từ Git root tới thư mục làm việc. Với phiên mở tại root, chỉ định thêm AGENTS.md của vùng sẽ sửa. Không dựa vào tự nạp thư mục .agents. |
| Antigravity | [Customization discovery](https://antigravity.google/docs/customization-discovery/) và [rule activation](https://antigravity.google/docs/learn/prompting/) mô tả AGENTS.md/GEMINI.md tại workspace và ancestor. GEMINI.md chỉ dẫn về AGENTS.md khi client cũ cần. Mở trực tiếp hoặc gọi bằng tên đúng Rules chuyên biệt khi task cần. Frontmatter manual tránh always-on trên client hỗ trợ. Bản cài IDE local có package version 1.107.0. Chưa xác minh discovery bằng session của bản cài. |
| OpenCode | [Instructions](https://opencode.ai/docs/instructions/) mô tả AGENTS.md theo thư mục và `instructions` dành cho file bổ sung. Dùng AGENTS.md với đường dẫn task rõ ràng. Với phiên bản khác cơ chế hoặc loader bị cấu hình tắt, truyền đường dẫn workspace và vùng trong prompt. Không dùng glob nạp toàn bộ .agents. Không tạo cấu hình project trùng AGENTS.md. |

Không tìm thấy executable OpenCode trong PATH hoặc các vị trí local đã khảo sát. Version và Rules thực tế của OpenCode trên máy chạy model còn chưa xác minh. Không suy từ tài liệu phiên bản hiện tại sang bản cài chưa biết.

## OpenCode với GPT-OSS 20B local

- Khi có máy chạy OpenCode, ghi version qua `opencode --version` và đối chiếu tài liệu đúng phiên bản. Chọn model GPT-OSS 20B local đã có, đối chiếu tên model và endpoint được Owner cấp. [OpenCode Models](https://opencode.ai/docs/models/) mô tả local discovery và thiết lập custom endpoint. Phiên bản cũ có thể dùng schema khác.
- Đặt mục tiêu context 65.536 tokens cho cả thông số client và runtime local. Quota client không tự làm Ollama tăng cửa sổ context. Xác minh cửa sổ thực tế và tài nguyên trước khi dựa vào mục tiêu. Không chuyển sang cloud khi local thiếu cấu hình.
- Khi được phép xác minh, mở phiên đọc-only với [mẫu Task Specification](TASK_SPECIFICATION.md). Yêu cầu agent nêu AGENTS nào đã áp dụng và giới hạn thực thi, tìm một UC cụ thể rồi dừng. Lặp theo từng client và thư mục mở phiên nếu cần. Chưa chạy model, ứng dụng hoặc kiểm tra phiên agent trong task tài liệu này.
