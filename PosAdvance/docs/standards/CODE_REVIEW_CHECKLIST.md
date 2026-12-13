# POS Advance — Code Review Checklist

Truy vết UC quan trọng: Frontend → API → Controller → Application Service →
Domain Logic → Repository → Database. AI/RAG: Frontend → AI API →
Authorization → Retrieval → Context Builder → LLM Provider → Citation → Response.
Báo cáo ghi entry point, file/method chính, helper quan trọng, dependency,
permission/tenant scope, transaction/pipeline boundary, kết quả + lỗi.

Reviewer kiểm tra: business correctness; readability; maintainability; naming;
comment tiếng Việt; method organization; duplicate code; Common/Shared reuse;
module ownership; dependency direction; security (authorization, tenant
isolation, WorkingContext); transaction/concurrency/idempotency; API
consistency; frontend component reuse; design token reuse; UI consistency;
hard-coded styles; AI/RAG modularity; khả năng debug/mở rộng.
Vi phạm: sửa trong phạm vi cấp phép, kiểm tra ảnh hưởng liên module.
Không refactor hình thức toàn repo nếu không phục vụ nghiệp vụ/bảo trì.
Trạng thái UC chỉ: IMPLEMENTED_STATIC / PARTIAL / BLOCKED_DECISION /
REVIEW_REQUIRED / VERIFIED_RUNTIME (chỉ khi đã chạy kiểm chứng thật).
