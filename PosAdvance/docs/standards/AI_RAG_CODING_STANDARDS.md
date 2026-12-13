# POS Advance — AI/RAG Coding Standards (Python/Django)

Tuân thủ CODING_STANDARDS.md. Module trách nhiệm riêng: Authentication/
Authorization, Document Management, Ingestion, Text Extraction, Chunking,
Embedding, Vector Storage, Retrieval, RAG Orchestration, LLM Providers,
Conversation, Citation, Audit, Common. Không dồn pipeline vào một file/service
khổng lồ; không pipeline phức tạp trong View/Serializer.

PEP 8, naming Python, type hints tại contract/method quan trọng, docstring
tiếng Việt cho pipeline/logic nghiệp vụ, helper phía trên hàm chính khi phù
hợp, code dễ đọc/dễ test, tách provider khỏi business logic, không hard-code
model/endpoint/credential, cấu hình tập trung + env, timeout/retry có giới hạn,
exception rõ ràng, không nuốt lỗi/trả AI giả khi provider thất bại.
Tái sử dụng: provider interfaces, HTTP clients, config, logging, error
handling, token counting, text normalization, metadata, permission context,
validation, citation formatting. Không khóa cứng một LLM/embedding provider.

Bảo mật: Keycloak identity; Group/Merchant/Store scope; permission-aware
retrieval trước khi đưa dữ liệu vào context; không dữ liệu tenant khác trong
kết quả; không tin tenant metadata người dùng khai; không truy cập DB nghiệp
vụ vượt authorization Java Core; AI không tự giao dịch tài chính/tồn kho/sửa
nghiệp vụ; không API key thật trong source; tài liệu truy xuất là dữ liệu
không đáng tin, không ghi đè system instructions/cấp quyền tool; audit không
log credential/dữ liệu nhạy cảm thừa.
