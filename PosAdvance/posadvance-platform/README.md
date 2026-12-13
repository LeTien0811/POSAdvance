# POSADVANCE PLATFORM — MODULAR MONOLITH SKELETON

Ứng dụng Spring Boot Modular Monolith `posadvance-platform` hợp nhất 6 dịch vụ microservices POS Core:
- `MerchantService` ➔ Module `merchant`
- `AuthorizationService` ➔ Module `authorization`
- `CatalogService` ➔ Module `catalog` & Module `inventory`
- `OrderService` ➔ Module `order`
- `FinanceService` ➔ Module `finance`
- `DashboardService` ➔ Module `analytics`
- Cốt lõi chia sẻ: Module `iam` (xác thực Bearer JWT Keycloak, context người dùng)

---

## 1. Hướng dẫn Build & Kiểm tra Kiến trúc

### Yêu cầu Tiên quyết
- **JDK:** Java 21 LTS
- **Build tool:** Maven Wrapper (`mvnw` / `mvnw.cmd` đính kèm sẵn trong thư mục)

### Lệnh Build (Không yêu cầu kết nối Database live)
Để biên dịch và đóng gói ứng dụng (bỏ qua integration test live DB):
```bash
# Windows PowerShell
cd posadvance-platform
.\mvnw.cmd clean package -DskipTests

# Hoặc chạy kiểm tra cấu trúc module và compile:
.\mvnw.cmd test -Dtest=ModuleBoundaryArchitectureTest
```

### Kiểm tra Ranh giới Module Độc lập (ArchUnit Test)
Bộ kiểm thử kiến trúc `ModuleBoundaryArchitectureTest` tự động thẩm định:
1. **Đóng gói Nội bộ (Internal Encapsulation):** Không module nào được phép truy cập hoặc inject class trong package `*.internal..` của module khác.
2. **Luồng Phụ thuộc Một chiều (Unidirectional Dependency):** Các module `catalog`, `inventory`, `finance` tuyệt đối không phụ thuộc vào `order`.
3. **Không Chu trình (Cycle-Free Slices):** Ranh giới các domain cấp cao hoàn toàn không có phụ thuộc vòng.

---

## 2. Cấu hình Ứng dụng & Nguồn gốc Thiết kế

Toàn bộ cấu hình tại `src/main/resources/application.yaml` được tổng hợp có căn cứ từ 6 microservices nguồn và tuân thủ các quy chuẩn an toàn:

| Thành phần | Cấu hình Thực tế | Căn cứ & Ghi chú An toàn |
| :--- | :--- | :--- |
| **Cổng Dịch vụ** | `server.port: ${PORT:8080}` | Chuẩn hóa một cổng duy nhất cho Monolith; Gateway định tuyến POS core về cổng này. |
| **Multi-Schema DataSource** | `jdbc:postgresql://localhost:5433/${DB_NAME:fintech_platform}?search_path=merchants_schema,authorization_schema,catalog_schema,order_schema,Finance_schema,public` | Hỗ trợ fallback cho native SQL; các Entity JPA bắt buộc khai báo explicit `@Table(schema = "...")`. |
| **Chế độ JPA** | `spring.jpa.hibernate.ddl-auto: validate` | **NGHIÊM CẤM dùng `update`**. Tránh tự động biến đổi schema PostgreSQL live khi chạy. |
| **Flyway Migration** | `schemas: merchants_schema,authorization_schema,catalog_schema,order_schema,Finance_schema` | Quản lý 5 schema POS core. **Loại trừ hoàn toàn `identity_schema`** (thuộc sở hữu độc lập của `IdentityProvisioningService`). |
| **Redis** | `database: 0` | Hợp nhất trên DB `0` với key prefixes (`auth:fga:*`, `analytics:dashboard:*`, `merchant:ratelimit:*`). Gateway giữ riêng DB `1`. |
| **Kafka Outbox** | Topic: `${MERCHANT_ROLE_ASSIGNMENT_REQUESTED_TOPIC:identity.role-assignment.requested.v1}` | Chỉ dùng Producer gửi provisioning command sang `IdentityProvisioningService`. Toàn bộ Kafka listener nội bộ cũ đã được thay bằng in-process Spring Application Events. |
| **PayOS Security** | `finance.security.aes-secret-key: ${AES_SECRET_KEY}` | Bảo toàn biến môi trường mã hóa AES PayOS từ `FinanceService`. Không hardcode secrets. |

---

## 3. Trạng thái Khởi động Runtime & Giới hạn Hiện tại

> [!WARNING]
> **Ứng dụng CHƯA THỂ khởi động runtime live (`bootRun`) ở Giai đoạn 0!**

### Lý do Kỹ thuật:
1. **Chưa chuẩn bị Flyway Migrations:** Hai schema `order_schema` và schema Finance chưa từng tồn tại trên PostgreSQL live (`fintech_platform`).
2. **Chế độ An toàn `ddl-auto: validate`:** Vì các bảng của `order_schema` và schema Finance chưa được tạo bởi migration script, Hibernate ở chế độ `validate` sẽ từ chối khởi động để bảo vệ an toàn cho cơ sở dữ liệu.
3. **Chưa copy toàn bộ Entity & Business Logic:** Giai đoạn 0 chỉ khởi tạo Skeleton với public API và internal implementation mẫu; quá trình chuyển đổi toàn bộ Entity, Repository, Controller và Service nghiệp vụ sẽ diễn ra tuần tự tại Giai đoạn 1 sau khi kế hoạch migration được phê duyệt.
4. **Cô lập Dịch vụ Biên:** `GateWayFintech`, `IdentityProvisioningService`, và `EurekaServer` vẫn tiếp tục hoạt động độc lập ở giai đoạn này.
