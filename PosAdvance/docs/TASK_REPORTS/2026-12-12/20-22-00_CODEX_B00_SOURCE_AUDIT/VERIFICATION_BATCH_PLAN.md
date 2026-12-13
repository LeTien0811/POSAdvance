# B00 — Verification batch plan

Mục tiêu là đưa candidate sau Portal Split đến build tái lập và kiểm chứng có bằng chứng, theo cụm thay đổi. B00 đã rà tĩnh; batch sau phụ thuộc phạm vi triển khai và quyền execution được Owner cấp. Giữ toàn bộ trạng thái test/verify NOT_RUN trong Workbook hiện hành.

## 24 nhóm trong Workbook V2

`12_Blocked_Decisions!A2:G25` ghi 20 NEEDS_DECISION, một CONFIGURATION_PENDING, hai TECHNICAL_PENDING và một RUNTIME_VERIFICATION_PENDING. Dashboard B17 đếm đúng trạng thái NEEDS_DECISION. Phương án trong workbook là đầu vào thảo luận. Các trường Owner Decision đang trống.

| Nhóm | Chủ trì | Điểm cần xử lý |
|---|---|---|
| 01 | Owner · nghiệp vụ | REN-05/COM-04: fallback email đã đến khi recall không khả thi. DEC-04 đã duyệt hủy APPROVED trước APPLIED độc lập với transport. |
| 02 | Owner · security | AUTH-08/11: System Role/Biz Role, catalogue View/Action System và AI. Chọn permission reference code/id theo contract là kỹ thuật. |
| 03 | Owner · kiến trúc | GRP-05/06: owner implementation FINANCE/SALES/INVENTORY và readiness projection. Group sở hữu Capability đã chốt. |
| 04 | Owner · nghiệp vụ | MER-04/STO-04: actor, provenance/cascade/recovery, CLOSED Store. Schema version là phần kỹ thuật theo chính sách. |
| 05 | Owner · nghiệp vụ | MER-06: xử lý route legacy và dữ liệu Merchant Owner lịch sử. Onboarding mới đã Group-first. |
| 06 | Owner · security | CAT-01/03/08, PRD-05: System Actor canonical và seed/grants; áp dụng quy tắc Category đã được duyệt. |
| 07 | Owner · kiến trúc | PRD-01 atomic Product+Category+giá/VAT, unique ownership/invariant, CAT-09/10 scope. Biểu diễn constraint theo contract là kỹ thuật. |
| 08 | Owner · nghiệp vụ | Pricing fallback, AUTO_FROM_COST và cost contract, Promotion legal/budget/claim/obligation/loyalty/tie-break. So ADR/UC hiện hành trước khi xin chốt. |
| 09 | Owner · nghiệp vụ/security | Inventory valuation, tồn âm, hạn dùng, reservation TTL/payment obligation, opening/readiness và quyền đọc. Scoped batch query là kỹ thuật khi semantics/quyền đã rõ. |
| 10 | Owner · nghiệp vụ | ORD-04 credit/giao sau/partial fulfilment, ORD-05 work ticket, ORD-09 reconcile/compensation. |
| 11 | Owner · tài chính | FIN-01/02/03 quỹ và FIN-07 debt/counterparty. |
| 12 | Owner · nghiệp vụ | ACC-08/09 sổ/disable/retention, DOC-03/07 ký số, EIV-01–08 provider/pháp lý/tax flow. |
| 13 | Owner · security | Quyền tax lookup riêng và cơ chế PayOS sandbox. Giữ fail-closed hiện có trong lúc xác minh. |
| 14 | Owner · kiến trúc | Product read tenant-scoped, authorization context/changes, Document/E-Invoice UI, Category tree/adopt. Nối caller khi contract đã có là kỹ thuật. |
| 15 | Owner · security | Core Auth Machine Service, registry machine.*, WorkingContext, View/Action và revalidation job. |
| 16 | Owner · kiến trúc | Kafka topic/schema/ACL/DLQ và mô hình worker CPU/GPU. |
| 17 | Owner · kiến trúc | Knowledge Unit/Graph, module rename, parser/retrieval và chính sách 4-eyes. |
| 18 | Owner · kiến trúc | Phạm vi endpoint còn thiếu trong Contract v1; approve/publish, list, download, lifecycle và index. |
| 19 | Dev/Ops · cấu hình | Retention/quota/retry/timeout/GPU/alert/quality gate. Dùng policy đã duyệt để chọn thông số kỹ thuật; chuyển Owner riêng nếu giá trị định nghĩa chính sách dữ liệu, quyền hay chi phí chưa chốt. |
| 20 | Owner · nghiệp vụ/kiến trúc | Model winner sau benchmark được phép, fine-tune/quantization gate, Business Facts/khung thuế, streaming contract. SSE/WS có thể xử lý kỹ thuật khi yêu cầu contract đã rõ. |
| 21 | Owner · kiến trúc/security | Hai portal Keycloak/BFF audience/redirect/isolation và contract System members/audit/reconciliation. |
| 22 | Dev · kỹ thuật | Hợp nhất token và rà sử dụng ng-zorro theo Design System, không tự đổi branding. |
| 23 | Dev/Ops · kiểm chứng | Flyway V5_52/V5_53, canonical Store và actuator allowlist. Kiểm quyền/cấu hình hiện có; mở rộng public surface nếu cần là quyết định security riêng. |
| 24 | Dev · kỹ thuật | Đối chiếu 202/201, APPROVE/PUBLISH, lifecycle/variant/cancel với Contract v1; ghi v1.1. Bất đồng có hệ quả nghiệp vụ cần quyết định theo mục 18. |

## Các batch sau B00

| Batch | Phụ thuộc | Phạm vi và gate |
|---|---|---|
| B01 · Recover/build | Candidate pinned, donor hash, phạm vi source/verification được duyệt | Wrapper/lock/assets/PostCSS/profile/harness tối thiểu; compile bốn POM và hai portal, compile Python. Lưu toolchain, lệnh, exit code, log đã bỏ bí mật. |
| B02 · Core contracts và security | B01, DEC 02/03/05/06/07/09/13 theo luồng | Ưu tiên BUG-001/002/003/008. Rà authorization, binding, role/scope, giữ chỗ và transaction rollback. Chạy unit/focused guarded tests có liên kết chứng cứ. |
| B03 · Runtime và database | B01; dùng kết quả B02 cho use case phụ thuộc | PostgreSQL/Keycloak/Redis/Kafka/Camunda isolated theo app. Context/Bean tests, schema validation, canonical Store và JPQL. Migration chỉ khi có quyền riêng và môi trường đúng. Kiểm cả DB trống và baseline fixture hợp lệ theo kế hoạch đã duyệt. |
| B04 · Portal integration | B01, Core/Gateway smoke, DEC 02/06/14/21 theo route | Test BFF cookies, issuer/audience, route cho cả hai portal, 401/403/503, cross-portal/tenant deny, UI loading/empty/error, coverage System ngoài guard hiện có. Retest BUG-004/006. |
| B05 · Machine Service | B01, DEC 15–21 theo feature, schema/runtime cô lập | Django schema/pgvector, authorization Core, scoped retrieval, job revalidation, retry/DLQ, worker CPU/GPU và API contract. Retest BUG-007. |
| B06 · Regression và bàn giao | Các gate bắt buộc có kết quả thật | Chạy tập test áp dụng trong sheet 05/06/09/10/13/15, so UI/API/DB/audit. Chỉ cập nhật kết quả đã có evidence. Đưa bộ evidence cho Owner review theo gates của Dashboard, không dựa trên tỷ lệ tùy chọn. |

Mỗi lượt chạy ghi candidate hash, application, test ID/selector, actor/tenant fixture, profile cô lập, kết quả thực tế và artifact đã lược dữ liệu nhạy cảm. Nếu bị chặn, ghi dependency/decision ID cùng điều kiện mở. Không suy PASS từ stub, compile, log cũ hoặc test chạy rỗng. Các batch độc lập có thể tiếp tục trong phạm vi được duyệt dù nhóm quyết định khác còn mở.
