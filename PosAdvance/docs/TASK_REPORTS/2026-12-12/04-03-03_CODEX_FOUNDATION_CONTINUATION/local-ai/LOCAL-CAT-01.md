# LOCAL-CAT-01 — Giới hạn phân trang và sắp xếp Category

| Trường | Nội dung |
|---|---|
| Task ID và mục tiêu | LOCAL-CAT-01, MAINTENANCE. Làm ổn định input phân trang và sort cho hai endpoint đọc Category hiện có. |
| Repository và phạm vi chỉnh sửa | /home/vance/Documents/PosAdvanceSource/fix. Chỉ phần search/read của CategoryController, CategoryQueryApiImpl, CategoryRepository nếu cần, và test source tập trung cùng module. |
| UC và Business Rules | CAT-07 và CAT-08. Phân trang bị giới hạn. Giữ Category SYSTEM và Merchant đúng nguồn, giữ cấu trúc phẳng và quyền hiện hành. |
| Required Reading | Hai AGENTS áp dụng, INDEX, hai UC được giao, method search của CategoryController và sort field caller. Không cần toàn Modular Product. |
| Source Entry Points | category/internal/web/CategoryController.search và searchSystemCategory dùng ManagePage.parseSort, gọi CategoryQueryApi.searchForMerchant/searchForSystem. CategoryQueryApiImpl nối CategoryRepository. Frontend đọc ở core/services/products/category.service.ts. |
| Dependencies | API wrapper và Pageable đang có. Đọc caller và repository để chọn các field sort hợp lệ. Nếu phát hiện thiếu authorization/tenant scope, ghi finding riêng và chuyển Codex, tránh cấp thêm quyền trong task này. |
| Allowed Changes | Sort allowlist, ổn định kết quả khi bằng nhau, normalize số trang/kích thước và lỗi tham số phù hợp contract hiện có. Chỉ chỉnh đường dẫn đã giao sau khi nhận quyền ghi. |
| Forbidden Changes | Không sửa Category write/assignment, Product, Role/Permission, schema, dữ liệu hoặc contract UI ngoài phạm vi. Không chạy ứng dụng, build/test, SQL/provider. |
| Acceptance Criteria | Sort mặc định hiện có tiếp tục chạy. Sort hợp lệ từ frontend được giữ. Sort tùy ý hoặc direction lỗi được chặn có kiểm soát. Giới hạn 1–100 giữ nguyên. Một trang rỗng vẫn đúng contract. Không đổi tập Category trả về theo scope. |
| Verification Scope | Rà tĩnh route, field entity, sorting/caller và diff. Test source chỉ tập trung regression đã phát hiện. Không chạy test. |
| Completion Evidence | Liệt kê field hợp lệ thực tế, hành vi lỗi và method sửa, diff của task, verification NOT RUN. |
| Checkpoint và Handover | Append tiến độ vào báo cáo task. Ghi field/caller đã kiểm tra và lỗi còn lại. Bàn giao quyền ghi cho Owner trước khi người khác sửa cùng file. |
