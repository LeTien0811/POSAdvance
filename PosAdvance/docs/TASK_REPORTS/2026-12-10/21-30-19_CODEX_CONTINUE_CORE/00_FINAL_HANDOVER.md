# Bàn giao — checkpoint PKG-02-03-04

- Task ID: 2026-12-10_21-30-19_CODEX_CONTINUE_CORE; Agent: CODEX.
- Bắt đầu: 2026-12-10 21:30:19; kết thúc checkpoint: 2026-12-10 22:07:57 +0700; timezone Asia/Ho_Chi_Minh.
- Repository: /home/vance/Documents/PosAdvanceSource/fix/PosAdvance; branch: main; baseline HEAD: c5dc669abaccaf885f165c76f18215bdbcaded45.
- Phạm vi: tiếp tục Member, Merchant, Store, Group và Authorization theo yêu cầu Owner; tham chiếu báo cáo 21-13-36_CODEX_REWORK_CORE.
- Overall/source: PARTIAL. Không đánh dấu toàn bộ use case hoàn thành hay sẵn sàng kiểm thử tích hợp.
- Đã bổ sung source: working context/history, API đọc/ghi/kích hoạt/kết thúc/đổi Role/kỳ hạn; bootstrap Owner; Group upgrade và liên kết Merchant; Role pool theo Group; Authorization đối chiếu working/Role và tổ chức. Mỗi bước cần developer review do chưa compile.
- Các controller mới: MemberWorkingController và GroupUpgradeController; DTO session bổ sung GROUP. Source migration V5_33–V5_38 chưa chạy, không thay thế V5_32.
- Còn thiếu: nối Invitation accept an toàn với joinWorking; xử lý chuyển tiếp dữ liệu Store và dữ liệu cũ chưa đủ điều kiện backfill; hoàn thiện Group quản lý/cấp quyền và các use case chưa triển khai; đồng bộ frontend, scheduler và kiểm tra ranh giới module. Compatibility legacy vẫn được sử dụng trong context/authorization, chưa cutover hoàn toàn. requireNoLegacyWork có thể chặn thao tác khi legacy còn hiệu lực.
- Locking/concurrency: đã thêm khóa Merchant trước Group tại Authorization; cần review toàn bộ thứ tự khóa chéo các nhánh và kiểm tra đồng thời. Không khẳng định an toàn concurrency khi chưa kiểm thử.
- Migrations/backfill cần review kỹ, backup và kế hoạch triển khai; Group cũ hoặc dữ liệu không đủ bằng chứng bị fail-closed. Flyway đang tắt theo cấu hình hiện tại; Hibernate update không tạo được đầy đủ partial unique index/trigger. Không chạy SQL.
- Blockers: dependency nội bộ cần tiếp tục thực hiện; không có quyết định Owner mới được giả định. Đã nối checkpoint theo từng phạm vi vào trang Theo Dõi Công Việc trên Notion; chưa cập nhật từng hàng hiện hữu.
- Next: hoàn thành invitation và cutover working context, giải quyết dữ liệu cũ, kiểm thử transaction/locking và nối các luồng Group còn thiếu; sau đó developer review và tự chạy kiểm thử.
- Build/Test/Runtime/DB/SQL: NOT RUN / NOT EXECUTED; không commit hoặc push.
