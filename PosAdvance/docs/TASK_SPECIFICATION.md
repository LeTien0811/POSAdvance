# Task Specification và bàn giao phiên

Sao chép phần mẫu vào prompt hoặc hồ sơ task. Một task ưu tiên một kết quả có thể nghiệm thu, số ít UC và các đường dẫn ghi cụ thể. Tách task khi có kết quả độc lập. Gộp các dependency nội bộ cần thiết để hoàn thành kết quả đã giao.

## Mẫu

| Trường | Nội dung điền |
|---|---|
| Task ID và mục tiêu | ID, kết quả cần có, mode MAINTENANCE hoặc APPROVED_ARCHITECTURE_REFACTOR nếu áp dụng. |
| Repository và phạm vi chỉnh sửa | Git root, nhánh/HEAD, module, đường dẫn ghi được phép, phạm vi chỉ đọc. |
| Use Case ID và Business Rules | Mã UC, quyết định Owner/ADR đã duyệt, invariant và điều kiện không thuộc scope. |
| Required Reading | AGENTS áp dụng, đoạn Owner Decision, đúng Modular/UC hoặc checkpoint. Không liệt kê cả cây. |
| Source Entry Points | Đường dẫn, symbol, endpoint hoặc integration trace để bắt đầu. |
| Dependencies | Module/contract/caller chịu ảnh hưởng, dependency nội bộ cần thực hiện, quyết định bên ngoài còn thiếu nếu có. |
| Allowed Changes | Loại artifact, quyền kiểm chứng nếu đã cấp, người giữ quyền ghi từng đường dẫn. |
| Forbidden Changes | Hành động cấm trong task, boundary và cơ chế an toàn phải giữ. |
| Acceptance Criteria | Hành vi và failure paths quan sát được, tiêu chí tenant/transaction nếu liên quan. |
| Verification Scope | Những lệnh/target thực sự được phép và điều kiện an toàn, hoặc chỉ static review. |
| Completion Evidence | File/symbol thay đổi, diff giới hạn phạm vi, kết quả thật của kiểm tra, phần chưa chạy. |
| Checkpoint và Handover | Link task report, agent nhận tiếp, đường dẫn được bàn giao và bước kế tiếp. |

## Bắt đầu phiên với ít context

1. Mở đúng phạm vi, đọc AGENTS theo [workspace](../../AGENTS.md), task và nguồn được chỉ định. Dùng mã UC tại [INDEX](BUSINESS_SPECIFICATIONS/INDEX.md) và tìm symbol trước khi đọc file. Mở từng đoạn cần thiết. Bổ sung dependency khi có câu hỏi cụ thể.
2. Với GPT-OSS 20B qua OpenCode, dùng 65.536 tokens làm mục tiêu cấu hình, xác minh giới hạn thực tế của cả client và runtime local trước khi dựa vào con số này. Giữ khoảng trống cho reasoning, output và kết quả tool. Khi số đo khả dụng, bắt đầu chuẩn bị checkpoint quanh 70% context hoặc sớm hơn nếu output lớn. Đây là khuyến nghị, không phải quota cố định. Khi không có số đo, nhận biết qua đọc lặp, mất ràng buộc hoặc không còn đủ chỗ cho bước kế tiếp.
3. Chia vùng ghi không giao nhau nếu phối hợp nhiều agent. Giao cùng một phạm vi theo phiên nối tiếp. Chỉ dùng reviewer đọc khi cần phản biện độc lập. Không tự khởi động chuỗi agent lặp hoặc cho agent mở rộng scope để sửa lỗi lân cận.

## Checkpoint để đổi phiên

Ghi thêm vào task hiện có theo [Working Protocol](../.agents/rules/FINPOS-ai-working-protocol.md). Chỉ checkpoint khi có ích cho việc tiếp tục. Nếu còn đủ context, tiếp tục task ngay.

- Task ID, baseline, phạm vi và quyền ghi hiện tại.
- Tiêu chí đã hoàn thành, bằng chứng và tài liệu/đoạn đã đọc.
- File/symbol đã sửa, thay đổi dở dang và diff cần tiếp tục.
- Kiểm tra đã chạy, kết quả, lỗi thật và phần chưa được phép chạy.
- Công việc còn lại theo thứ tự, blocker hoặc quyết định thiết yếu nếu có, bước đầu tiên của agent kế tiếp.
- Bàn giao nêu agent cũ ngừng ghi, agent mới nhận những đường dẫn nào. Phiên mới xác nhận baseline/diff và các giới hạn đang áp dụng rồi tiếp tục phần dang dở. Không đọc lại toàn bộ repo hoặc chạy lại kiểm chứng nếu bằng chứng còn phù hợp.

Xem [cách nạp Rules theo client](AGENT_CLIENTS.md).
