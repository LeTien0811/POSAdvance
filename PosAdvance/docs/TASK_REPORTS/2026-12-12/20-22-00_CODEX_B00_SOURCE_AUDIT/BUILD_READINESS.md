# B00 — Build readiness

**Source hiện hành chưa đủ điều kiện build tái lập và startup.** Danh sách dưới phân loại theo pha lỗi. Nguồn ứng viên đã rà tĩnh, mọi lệnh dự kiến còn NOT_RUN.

## Compile và đóng gói

| ID | Mức chắc chắn | Bằng chứng |
|---|---|---|
| C-01 | Chặn frontend dependency install dạng khóa | Có `package.json` nhưng thiếu `package-lock.json`; checkout gốc có bản khớp. Không chạy `npm ci` trước khi có lock. |
| C-02 | Chặn resolve tài nguyên hai portal từ source | `src/styles.css:702–723` tham chiếu ba font `./assets/fonts/`; candidate thiếu cả thư mục. `angular.json` đưa stylesheet vào cả hai app và Merchant có thêm glob public và src/assets. |
| C-03 | Thiếu cấu hình xử lý CSS | Thiếu `.postcssrc.json`; package dùng Tailwind 4/PostCSS. Cần khôi phục plugin theo checkout gốc. Mức lỗi build hoặc output CSS cần xác minh bằng build. |
| C-04 | Thiếu entry point Maven Wrapper | Bốn POM hiện diện, script/properties wrapper vắng. Maven cài sẵn có thể compile với JDK 21 nếu toolchain và dependency resolution phù hợp. |
| C-05 | Cần kiểm chứng compiler/dependency | Dò import nội bộ Java/TS chưa thấy đường dẫn nguồn thiếu. Chưa có kết quả compile method signature, compiler plugin/BOM, Spring/Jackson/Lombok, TS export/template, npm peer tree. |
| C-06 | Đóng gói container | Thiếu Dockerfile app và Compose chính rỗng. Build app và build image là hai gate riêng. |

## Startup và hành vi runtime

| ID | Blocker hoặc gate | Evidence |
|---|---|---|
| R-01 | Tất cả module Spring cần profile cấu hình phù hợp | YAML dưới source resources vắng. Core và satellites có config Bean/props cho datasource, OAuth, Keycloak admin, Gateway Redis/BFF, Identity Kafka, Tax Camunda/workflow. `FlywayConfig.flyway(DataSource)` có nhánh gọi `flyway.migrate()` khi bật; startup context phải được đối chiếu cờ/schema trước khi cấp phép. |
| R-02 | Core thiếu capability và các provider theo luồng | BUG-001/002. Rà Spring context với Bean trực tiếp, optional, duplicate/ambiguity, transitive dependencies và security registrars. 503/409 theo luồng vẫn chặn nghiệm thu dù context lên được. |
| R-03 | Schema, JWT và providers chưa được kiểm chứng | V5_52/V5_53 và canonical Store baseline, JPQL parser, seed/grants, PostgreSQL/JWT issuer/audience, SMTP/PayOS sandbox và workflow chỉ đánh giá theo profile được duyệt. Chỉ ra nguồn migration từ `src/main/resources`, loại `target/classes`. |
| R-04 | Portal/Gateway contract và quyền | Hai proxy hiện chuyển `/api` và `/oauth2` tới Gateway localhost:8080. System Machine Service dùng `machineServiceUrl` và báo lỗi nếu thiếu. Cần chứng minh cookies, redirect, audience, route prefix, CSRF, cross-portal deny, các URL Product và System thực tế. |
| R-05 | Machine Service DB, worker và authorization | `config/settings.py`, migration marker trong các app, `requirements.txt` và BUG-007. Cần pgvector, schema tương thích, core authorization, worker/job queue và runtime provider có contract đã chốt. |
| R-06 | Test harness chưa sẵn sàng | Quy tắc backend ở OldSource yêu cầu guarded runner cho test có tài nguyên; runner `scratch/run_guarded_backend_tests.py` vắng trong candidate. Gateway/Identity hiện có `@SpringBootTest`; Tax không có source test; System Portal có một spec cho guard, còn thiếu coverage cho các luồng khác. Exit code khi không phát hiện test không được ghi PASS. |

## Dependency graph và thứ tự

```text
Build-time
  JDK 21 + Maven + artifact registry -> Core | Gateway | Identity | Tax
  Node/npm + lockfile + PostCSS + assets -> Angular workspace
  Angular workspace / shared source -> Merchant Portal | System Portal
  Python 3.12 + requirements -> Django Machine Service

Runtime
  Merchant Portal -> Gateway/BFF -> Core
  System Portal -> Gateway/BFF -> Core
  System Portal -> Machine Service base URL -> Django -> Core Auth
  Gateway -> Keycloak + Redis; service discovery theo route/profile
  Core -> PostgreSQL + Keycloak; Kafka/SMTP/PayOS/workflow theo tính năng
  Identity -> Kafka + Keycloak + PostgreSQL; native identity gọi Core
  Tax -> Camunda runtime + Core callback; token endpoint theo profile
  Django -> PostgreSQL/pgvector + Keycloak JWKS + Core Auth
  Django jobs -> Kafka/worker/runtime providers theo contract và quyết định
```

Khôi phục input trước. Compile Core trước để phát hiện contract cross-module, ba POM vệ tinh có thể compile riêng, rồi build hai portal và kiểm tra Python. Compile test sau main. Chạy test thuần đã phân loại trước test context, repository và integration. PostgreSQL/Keycloak/Redis/Kafka/Camunda cô lập phải sẵn theo từng profile trước startup/integration. E2E hai portal sau khi API, quyền và tenant isolation đã qua test.

## Lệnh dự kiến khi Owner cấp phép

Dùng clean staging, JDK 21, Maven của repo hoặc Maven đã chốt. Lệnh compile dưới đây không chạy test. `test-compile` chỉ chuẩn bị test classpath.

```bash
mvn -f PosAdvance/posadvance-platform/pom.xml clean compile
mvn -f PosAdvance/GateWayFintech/pom.xml clean compile
mvn -f PosAdvance/IdentityProvisioningService/pom.xml clean compile
mvn -f PosAdvance/TaxOSCamunda/pom.xml clean compile

mvn -f PosAdvance/posadvance-platform/pom.xml test-compile
mvn -f PosAdvance/GateWayFintech/pom.xml test-compile
mvn -f PosAdvance/IdentityProvisioningService/pom.xml test-compile
mvn -f PosAdvance/TaxOSCamunda/pom.xml test-compile
```

| App | Test target dự kiến |
|---|---|
| Core | Sau khi phân loại test thuần, `mvn -f PosAdvance/posadvance-platform/pom.xml -Dtest=CategoryControllerSortTest test` là selector khởi điểm. Chỉ dùng Maven trực tiếp với test đã xác định thuần và scope được cấp. Repository/startup/security integration qua runner có guard. |
| Gateway | Target `GateWayFintechApplicationTests` qua runner có guard và profile Redis/Keycloak cô lập. Chờ runner + plan. |
| Identity | Target `IdentityProvisioningServiceApplicationTests` và listener regression qua runner có guard, Kafka/DB/Keycloak cô lập. Chờ runner + plan. |
| Tax | `test-compile` cho baseline; chưa có test Java hiện hành. Focused client/worker smoke cần profile Camunda/token cô lập, source test hoặc harness đã duyệt. |

Angular, chạy từ workspace `MerchantPosAdvanceUi/` sau khôi phục. Node 22.12+ thuộc nhánh 22 hoặc nhánh 24 đáp ứng engine Angular CLI/jsdom trong lock, chọn phiên bản tương thích npm 11.13.0.

```bash
npm ci
npm run build:merchant
npm run build:system
npm run test:merchant -- --watch=false
npm run test:system -- --watch=false
```

System có `system-auth.guard.spec.ts` với năm ca theo source. Kiểm tra runner report có phát hiện các ca này và bổ sung coverage theo batch B04. Shared được kiểm qua hai app, không có build/test target riêng.

Machine Service, từ `ai-rag-service/`. Chạy dependency install trong venv riêng. Chỉ chạy Django test khi đã rà selectors/settings, `DATABASE_URL` trỏ DB test dùng một lần và có quyền rõ ràng để test runner tạo schema/test database. Ca thuần có thể chọn `SimpleTestCase` sau phân loại.

```bash
python3.12 -m venv .venv
. .venv/bin/activate
python -m pip install -r requirements.txt
python -m compileall -q apps config manage.py
python manage.py check
python manage.py test apps.common apps.membership_projection apps.rule_governance apps.legal_knowledge apps.ai_orchestration apps.inference_runtime
```

Đề xuất kiểm tra cú pháp Compose sau khi manifest đầy đủ trong batch kế tiếp, qua `docker compose -f <file> config --quiet` trên config cô lập. Migration và provider side effects có scope cấp phép riêng.
