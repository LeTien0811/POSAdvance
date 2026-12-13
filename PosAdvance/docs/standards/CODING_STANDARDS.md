# POS Advance — Coding Standards (quy tắc chung)

Áp dụng cho Backend Java/Spring Boot, Frontend Angular/TypeScript/PrimeNG,
AI/RAG Python/Django và Integration Contracts. Owner ban hành 12/12/2026.
Tài liệu chi tiết: BACKEND_CODING_STANDARDS.md, FRONTEND_CODING_STANDARDS.md,
FRONTEND_DESIGN_SYSTEM.md, AI_RAG_CODING_STANDARDS.md, CODE_REVIEW_CHECKLIST.md.
Lưu ý: `.agents/rules/FINPOS-*` được AGENTS.md tham chiếu nhưng không có trong
archive bàn giao 12/12/2026 — cần Owner/Codex bổ sung hoặc xác nhận đã thay thế.

## Đọc trước khi làm
AGENTS.md root + vùng source; rules/skills/workflows trong `.agents/` (trigger
manual không tự nạp); Owner Decisions, Business Specifications, UC liên quan;
convention/cấu trúc/pattern/shared component hiện có. Không tạo kiến trúc mới
khi kiến trúc hiện tại đáp ứng. Mâu thuẫn quy tắc: ghi rõ nguyên nhân, xử lý
theo phạm vi được cấp phép.

## Readability & maintainability
Source phải để Owner tự đọc/hiểu/debug/phát triển tiếp không phụ thuộc AI.
Tên class/method/variable/component/parameter: tiếng Anh rõ nghĩa nghiệp vụ.
Comment/tài liệu giải thích source: tiếng Việt có dấu. Mỗi method/component
một trách nhiệm rõ ràng; logic tuyến tính; guard clause/early return; hạn chế
nested condition; không lạm dụng abstraction/generic/pattern/cú pháp rút gọn;
không magic number/string cho quy tắc nghiệp vụ; không God Class/Service/
Component; không implementation hình thức; không dead code/import thừa/
debug log/mock production thừa.

## Tổ chức hàm/method (Java, TypeScript, Python)
1. Constants/cấu hình. 2. Fields/state/dependencies. 3. Constructor/init.
4. Hàm phụ trợ. 5. Validation/normalization. 6. Mapping. 7. Nghiệp vụ chính.
Hàm phụ đặt phía trên hàm chính nó phục vụ hoặc nhóm rõ phía trên luồng chính;
hàm chính theo trình tự nghiệp vụ. Không đổi thứ tự nếu ảnh hưởng lifecycle,
initialization, DI hoặc runtime behavior của framework.

## Comment tiếng Việt
JavaDoc/TypeScript doc/Python docstring/comment nội bộ tại nơi cần giải thích:
mục đích nghiệp vụ, input/output quan trọng, trình tự luồng chính, validation,
permission/tenant scope, chuyển trạng thái, transaction/locking/rollback,
công thức, ngoại lệ, dependency liên module, lý do kỹ thuật không hiển nhiên.
Tham chiếu UC ID/Business Rule ID khi có căn cứ. Không comment máy móc từng
dòng; không dùng comment che giấu code phức tạp/thiếu rõ ràng.

## Tái sử dụng
Tìm thành phần tương đương trước khi tạo mới. Một class: private helper.
Nhiều class cùng module: internal helper/component. Logic kỹ thuật dùng chung
nhiều module: Common/Shared. Business Rule chuyên biệt: module sở hữu.
Liên module: public API/contract. Không sao chép logic; Common/Shared không
chứa toàn bộ nghiệp vụ; không dependency ngược Common → domain internal.
Thay đổi thành phần dùng chung: kiểm tra mọi caller, đánh giá regression.
