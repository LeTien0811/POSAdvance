# Cần thực hiện trước khi lên product

## PosAdvance — Checklist bắt buộc trước Production

Quyết định Owner ngày 11/12/2026: ưu tiên hoàn thiện nghiệp vụ trước; HTTP Security Hardening thực hiện cuối, trước khi public hệ thống. Không trì hoãn phân quyền nghiệp vụ, tenant isolation, transaction và tính toàn vẹn dữ liệu.

## 1. Hoàn thiện source nghiệp vụ

- [ ]  Hoàn thiện các module nghiệp vụ và tích hợp UI trong phạm vi đã duyệt.
- [ ]  Giữ Hibernate ORM/JPA nhưng loại bỏ automatic DDL (ddl-auto=update); chuẩn bị quản lý schema bằng Flyway. Không tự chạy migration trên database hiện hữu.

## 2. BẮT BUỘC — Review và test User Management trước khi test nghiệp vụ

**Nhắc Owner thực hiện bước này ngay khi chuyển từ implementation sang kiểm thử. Không bỏ qua.**

Tài liệu: [Xây Dựng quản lý hệ thống của Người Dùng](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

- [ ]  Common, IAM, xác thực và Setup Wizard.
- [ ]  Membership, MemberWorkingContext, History, khóa/mở khóa và vòng đời kỳ làm việc.
- [ ]  Invitation nhân viên GROUP/MERCHANT/STORE.
- [ ]  Working Renewal, chữ ký, phê duyệt cấp cao nhất, hủy trước APPLIED và Workflow replay.
- [ ]  Group, Merchant, Store; upgrade, binding và đình chỉ/khôi phục đúng nguồn DEC-01/02.
- [ ]  Role, Permission, Role Pool, replacement/retirement và Authorization.
- [ ]  Tenant isolation, Organization Branch, transaction fence; kiểm tra cả trường hợp truy cập sai phạm vi.
- [ ]  Scheduler, Notification, Audit, withdrawal và delivery UNKNOWN; không giả định SMTP recall.
- [ ]  Review migration V5_32–V5_51 và migration phát sinh sau đó; đối chiếu cấu hình Flyway/JPA và dữ liệu legacy.
- [ ]  Compile, test và kiểm chứng runtime trên môi trường cô lập đã được Owner duyệt; sửa lỗi và ghi bằng chứng.

Checkpoint 06 báo cáo SOURCE_IMPLEMENTED / REVIEW_REQUIRED cho integration; build, test, application, SQL, migration và provider đều NOT_RUN. Không coi báo cáo source là nghiệm thu 59 UC. Chỉ chuyển sang kiểm thử nghiệp vụ khi nền tảng người dùng đã được kiểm chứng đạt yêu cầu.

## 3. Review và test nghiệp vụ

- [ ]  Category, Product (hàng hóa/dịch vụ), Inventory/Stock, Order/Finance, Accounting/Document theo phạm vi đã duyệt.
- [ ]  Kiểm tra xuyên module, dữ liệu tồn kho, giá vốn, tiền, chứng từ và cách ly tenant.
- [ ]  Kiểm thử UI và các luồng thực tế của tiệm tạp hóa, tiệm sửa xe.
- [ ]  Nếu tích hợp AI, giới hạn dữ liệu theo quyền và nhánh; hệ thống nghiệp vụ vẫn hoạt động khi AI lỗi.

## 4. Pre-production Security Hardening — DEFERRED, bắt buộc trước public

- [ ]  CSRF phù hợp luồng Cookie/Bearer/Gateway/BFF thực tế; không bỏ qua vì dùng JWT.
- [ ]  CORS: origin, credentials, method/header đúng phạm vi.
- [ ]  Cookie: HttpOnly đối với cookie xác thực, Secure, SameSite, Domain/Path phù hợp; token/session revocation.
- [ ]  JWT signature, issuer, audience, expiration; Keycloak/Gateway/BFF contract.
- [ ]  Trusted Proxy, client IP, rate limiting, security headers; kiểm soát Swagger/Actuator/public endpoints.
- [ ]  Kiểm thử lại authorization, tenant isolation và các trường hợp tấn công liên quan.
- [ ]  HTTPS/TLS, secrets ngoài Git, quyền truy cập máy chủ và network; không public database/Redis/Kafka.
- [ ]  Backup, kiểm tra phục hồi, migration an toàn, log/monitoring, AWS Budget và cảnh báo chi phí.

Không public staging hoặc Production với bảo mật chưa đạt; môi trường dev phải được cách ly. Không tự bật Flyway, baseline, repair, clean hoặc chạy migration trên database thật nếu chưa có kế hoạch và phê duyệt.

## 5. Deployment và Pilot

- [ ]  Owner xác nhận toàn bộ điều kiện bắt buộc đã đạt, có bằng chứng kiểm chứng.
- [ ]  Triển khai AWS EC2 môi trường staging an toàn, kiểm tra tài nguyên và chi phí thực tế.
- [ ]  Mô phỏng bằng dữ liệu giả trước khi đưa dữ liệu thật vào hệ thống.
- [ ]  Pilot có kiểm soát tại tiệm tạp hóa và tiệm sửa xe; thống nhất việc lưu dữ liệu, giữ phương pháp đối chiếu sổ sách hiện tại và thu thập phản hồi.
- [ ]  Chỉ sử dụng tính năng hóa đơn/thuế/kế toán chính thức sau khi xác minh yêu cầu áp dụng.

**Thứ tự:** Hoàn thiện source → Review/test User Management → Review/test nghiệp vụ → Integration testing → Security Hardening → kiểm chứng lại → Deployment → Pilot.

Các ô chưa đánh dấu là việc cần thực hiện hoặc cần bằng chứng, không khẳng định source chưa tồn tại. Không thay đổi repository trong lượt ghi chú này.