# Decisions required

Các quyết định delegation, scope, một slot PENDING/WORKING, Store không Owner và Group upgrade đã được Owner chốt, không hỏi lại.

- **BLOCKED_DEPENDENCY:** Group role pool/organization branch, MemberWorking writer, locking, history và cutover chưa được triển khai; chưa phải quyết định Owner mới.
- **BLOCKED_DEPENDENCY:** Group Owner initial role và permission seed đáng tin cậy chưa được xác minh; cần đối chiếu seed hiện có, không bịa Owner bypass. Chỉ cần hỏi Owner nếu seed/policy thực sự thiếu sau đối soát.
- **Dữ liệu cần đối soát:** các bản ghi legacy xung đột hoặc thiếu thời hạn/timezone/provenance phải được người vận hành kiểm tra theo evidence; không tự chọn hay tự dựng lịch sử.
- **Deployment review:** xử lý ddl-auto update so với migration và bảo đảm index/trigger tồn tại; CSRF/cookie, trust proxy, JWT audience, Keycloak timeout, Redis và Flyway repair theo môi trường. Không thay config trong task.
