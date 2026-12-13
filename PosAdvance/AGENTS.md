# PosAdvance backend

Đọc [AGENTS.md của workspace](../AGENTS.md) nếu chưa có trong context và task hiện tại. Core là `posadvance-platform/`. Kiểm tra manifest và entry point thực tế khi làm với `GateWayFintech/`, `IdentityProvisioningService/` hoặc `TaxOSCamunda/`.

- Khi sửa hoặc review backend, đọc các mục áp dụng trong [Coding Standards](.agents/rules/FINPOS-coding-standards.md). Khi cần tìm contract, ADR, migration hoặc kiểm chứng, dùng [bản đồ nguồn backend](.agents/rules/FINPOS-mandatory-reading.md).
- Module sở hữu dữ liệu và ghi qua public API hoặc port được phê duyệt. Kiểm tra actor, permission, nhánh Merchant/Store và revalidation trong transaction. Không tự suy diễn migration/backfill. Test backend có tài nguyên chỉ chạy qua điều kiện an toàn và runner phù hợp đã được cho phép.
- Tra [đặc tả local](docs/BUSINESS_SPECIFICATIONS/INDEX.md) theo mã UC. Báo cáo trong `docs/TASK_REPORTS/` theo [Working Protocol](.agents/rules/FINPOS-ai-working-protocol.md).
