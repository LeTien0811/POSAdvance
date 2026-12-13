# B00 — Source audit

**Kết quả ngày 12/12/2026** · Rà tĩnh hoàn tất trong phạm vi build readiness. Candidate chưa đủ điều kiện build tái lập hoặc nghiệm thu runtime. Build, test, startup và migration đều `NOT_RUN`. Phạm vi ghi gồm năm báo cáo tại thư mục này.

## Repository gốc và candidate Muse

| Nguồn | Bằng chứng và giới hạn |
|---|---|
| `../PosAdvanceSource/PosAdvance` | Backend lịch sử, Git HEAD `c5dc669`, 292 đường dẫn trong index. Working tree có 253 deleted, 19 modified, 26 untracked tại lần kiểm kê. Nhiều module từng tracked là microservice lịch sử. Dùng file cấu hình theo module và kiểm tra provenance, không lấy Git HEAD làm đại diện source hiện hành. |
| `../PosAdvanceSource/MerchantPosAdvanceUi` | Frontend lịch sử, HEAD ref `f472bb8`, 221 đường dẫn trong index. Git báo không đọc được commit object/bad tree lúc audit. File vật lý vẫn dùng để đối chiếu hash và cấu hình. |
| `OldSource/` | Checkout đối chiếu Git HEAD `74a3c423`, trước đó quan sát ở `../PosAdvanceSource/fix`, được chuyển vị trí trong phiên. Có thay đổi working tree và nhiều artifact đã tracked. Dùng đường dẫn hiện tại và so theo từng file. |
| Candidate vật lý tại workspace | `PosAdvance/`, `MerchantPosAdvanceUi/`, `ai-rag-service/` có source sau Portal Split và hai entry point Angular. Root hiện thiếu metadata Git riêng. HANDOVER gọi candidate là `work/candidate-unified/`. B00 dùng các cây vật lý này làm đối tượng audit. |
| Archive và manifest | `CHECKPOINT.json` ghi `posadvance-muse.tar.gz` và hash của archive baseline. Không tìm thấy tarball Muse trong workspace và vùng đối chiếu đã kiểm tra. Hash của manifest local khớp checkpoint (`7652305f…e74`), chứa 2.113 đường dẫn và 1.360 Java. Candidate đang có delta so với manifest, đúng tính chất ứng viên. |

| Cây vật lý | Tệp gồm artifact | Java main/test theo source Maven | Delta trước manifest theo đường dẫn |
|---|---:|---|---|
| Backend | 3.780 | Core 1.317/47, Gateway 7/1, Identity 34/2, Tax 7/0 | 2.124 thêm, 3 thiếu, 163 đổi hash |
| Angular | 479 | — | 27 thêm, 0 thiếu, 6 đổi hash. Danh sách baseline vốn đã loại tài sản và lockfile cần phục hồi. |
| Machine Service | 101 | — | 101 thêm |

`ALL_CANDIDATES.diff` liệt kê 364 đường dẫn. Ba đường dẫn trong manifest vắng mặt cũng nằm trong diff: bản package viết hoa `authorization/api/Authorization/AuthorizationApi.java`, `ScopedPermissionAdapterContractTest.java`, `AuthoritativeMembershipFixture.java`. Cả ba là deletion tường minh trong diff (hunk mới +0,0), không đưa vào danh sách phục hồi. Số tệp vật lý bao gồm `target/`; các artifact đó có thể cũ và không chứng minh kết quả compile hiện hành.

## Đối chiếu code và manifest

- Bốn POM độc lập, cùng Java 21. Core, Gateway và Identity khai Spring Boot parent 4.1.0. Tax dùng Boot BOM 4.0.7, Camunda BOM 8.9.12 và plugin Boot 4.0.7. Dependency resolution, BOM/plugin compatibility, annotation processing Lombok, overload/factory method và API thư viện cần compile sạch. Không thấy reactor POM hoặc dependency Maven trực tiếp giữa bốn app.
- Dò đường dẫn import Java nội bộ tường minh dưới `com.posadvance` và `com.example` ở main/test cho thấy các type tham chiếu có file ứng viên. Dò import tương đối TypeScript/entry point và package root theo package.json không phát hiện đường dẫn thiếu. Phạm vi rà tĩnh này chưa kiểm chứng symbol export, signature, type inference, template/DI, profile, transitive dependency hoặc classpath từng lifecycle.
- Core: `CartService` lấy Product/ProductConfiguration qua provider; `OrderReservationIntegrationFence.tracked` cần `lockTracking`; `CashShiftWorkbookService` cần Excel template; `GroupCapabilityLifecycle` chọn owner theo capability và xác minh readiness. Thiếu adapter là blocker theo luồng. `KeycloakAdminConfig.keycloakAdminClient` và `FlywayConfig.flyway` là các điểm rà context/config riêng. Xem [findings](CRITICAL_FINDINGS.md) và [readiness](BUILD_READINESS.md).
- Angular: `angular.json` dùng `@ngx-env/builder` cho hai app, shared alias qua `tsconfig.json` trỏ tới `projects/pos-advance-shared/src/public-api.ts`. Hai app tiêu thụ CSS global chứa đường dẫn font thiếu. Shared là source library nội bộ, chưa khai target build riêng.
- Django: `manage.py` → `config.settings` → `config.urls` → app URL/view. Cấu hình DB PostgreSQL và pgvector cần xác minh với schema; các app migration chỉ có marker. Thư viện Kafka nằm trong chú thích requirements, worker chưa thấy trong candidate.

## Workbook và tài liệu đã đọc

AGENTS ở root, backend và frontend, sáu Coding Standards ngày 12/12, INDEX, Owner Decisions, HANDOVER và checkpoint Portal Split. Working Protocol được đọc từ checkout đối chiếu vì thiếu trong candidate. Rà tập trung theo luồng và finding hiện hành, dùng report cũ để định vị source.

Workbook V2 có 16 sheet. `01_Master_UseCase` chứa 190 UC gồm 60 Organization/IAM, 82 Core và 48 Machine Service. 23 IMPLEMENTED_STATIC, 123 PARTIAL, 27 BLOCKED_DECISION, 17 REVIEW_REQUIRED. 190/190 UC, 958/958 kịch bản `05_Test_Scenarios`, 20 security, 12 integration và 25 deployment đều NOT_RUN. `15_Owner_Manual_Test` có 193 dòng dẫn về bảng test. Đếm trực tiếp từ các bảng vì Dashboard chưa có cached values. Workbook và các nguồn đầu vào được đọc tại chỗ.
