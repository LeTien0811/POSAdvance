# Decisions required

Không có quyết định nghiệp vụ hoặc kiến trúc mới cần Owner chốt để bàn giao tài liệu.

| Hạng mục chưa xác minh | Ảnh hưởng |
|---|---|
| Version OpenCode, cơ chế nạp của bản cài và context hiệu dụng 65.536 | Cần kiểm tra trên máy có OpenCode và GPT-OSS 20B trước khi dựa vào con số hoặc cơ chế cụ thể. Không thay đổi cài đặt hệ thống. |
| Session thực tế của Codex, Antigravity và OpenCode | Đã đối chiếu cách nạp theo tài liệu chính thức và kiểm tra layout local. Chưa chạy phiên để chứng minh loader. |
| Guarded backend runner, SandboxJdbcGuard và architecture test được dẫn trong hồ sơ cũ | File vắng trong snapshot khảo sát. Chỉ ảnh hưởng task sau cần xác minh backend có tài nguyên. Giữ giới hạn execution và tránh chạy thay bằng Maven trực tiếp. |
| Chi tiết pháp lý hoặc source coverage trong export 12/12 | Ngoài scope chuẩn hóa. Giữ trạng thái theo nguồn, không suy approval hoặc kết quả test. |
