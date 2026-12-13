# Local AI task backlog

| Task | Phù hợp | Trạng thái |
|---|---|---|
| [LOCAL-CAT-01](local-ai/LOCAL-CAT-01.md) | GPT-OSS 20B | Giao được khi Owner cấp quyền ghi. Search Category theo scope hiện hữu. |
| [LOCAL-PRD-01](local-ai/LOCAL-PRD-01.md) | GPT-OSS 20B | Giao được khi Owner cấp quyền ghi. Rà và chỉnh validation read-only ở Product query. |
| Category assignment và Product create atomic | Codex | Cần đối chiếu Category ownership và Product single-category trong transaction. |
| Group-first, readiness, dừng nghiệp vụ, View/Action toàn hệ thống | Codex | Phụ thuộc [integration readiness](06_INTEGRATION_READINESS.md), authorization và transaction liên module. |

Giữ từng phạm vi ghi riêng. Nếu task chạm shared contract, bàn giao phạm vi đó theo thứ tự sau khi người giữ trước kết thúc. Các UC ngoài bảng chưa được phân tích đến mức giao implementation.
