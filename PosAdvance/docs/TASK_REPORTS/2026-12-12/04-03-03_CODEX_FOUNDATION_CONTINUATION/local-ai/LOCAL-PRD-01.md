# LOCAL-PRD-01 — Contract đọc Product Catalog

| Trường | Nội dung |
|---|---|
| Task ID và mục tiêu | LOCAL-PRD-01, MAINTENANCE. Chuẩn hóa bộ lọc và phân trang read-only của ProductQueryApi.search theo contract thực. |
| Repository và phạm vi chỉnh sửa | /home/vance/Documents/PosAdvanceSource/fix. Chỉ product/internal/service/ProductQueryApiImpl.java, product/internal/repository/ProductRepository.java và test nguồn tập trung nếu cần. |
| UC và Business Rules | PRD-03. Giữ khác biệt giữa truy vấn catalog và xác minh có thể bán. Không thêm Sell Action dựa vào kết quả tìm kiếm. |
| Required Reading | AGENTS workspace/backend, INDEX, PRD-03, chữ ký ProductQueryApi và source/caller tìm được qua tham chiếu symbol. |
| Source Entry Points | ProductQueryApiImpl.search và ProductRepository. Đối chiếu MerchantProductQueryApiImpl.searchProductsForPricing như đường query khác. Đọc core/services/products/product-management-query.service.ts để xác minh frontend contract, chỉ thay đổi nếu caller thật sự nằm trong phạm vi đã giao. |
| Dependencies | Enum/trạng thái có thật trong Product và contract repository. Truy ngược caller trước khi thay đổi mặc định. Nếu phải nối giao dịch xác minh bán, trả finding và chuyển Codex. |
| Allowed Changes | Normalize keyword/status có căn cứ, giới hạn query bằng cơ chế đã có và giữ kiểu Page/DTO hiện hữu. |
| Forbidden Changes | Không sửa Product write, Category assignment, giá, stock, authorization, readiness hoặc thêm giả endpoint. Không chạy ứng dụng, build/test, SQL/provider. |
| Acceptance Criteria | Keyword rỗng, status hợp lệ và không hợp lệ có hành vi xác định theo contract. Page/total ổn định theo query. Caller đã xác minh không bị đổi response shape hoặc scope. Không suy availability từ status catalog. |
| Verification Scope | Rà tĩnh derived query/JPQL, trường dữ liệu, true call sites và diff. Ghi rõ nếu không tìm thấy caller trực tiếp. |
| Completion Evidence | File/method, danh sách caller, input cases, chênh lệch contract và verification NOT RUN. |
| Checkpoint và Handover | Ghi phát hiện có file/symbol và phần còn lại vào checkpoint. Xác nhận quyền ghi trước khi mở task mới. |
