# POS Advance — Backend Coding Standards (Java/Spring Boot)

Tuân thủ CODING_STANDARDS.md. Modular Monolith hiện tại:
Controller nhận request, điều phối qua application API; Application Service
điều phối Use Case; domain logic tại module sở hữu; Repository truy cập dữ
liệu; DTO/Mapper trách nhiệm rõ ràng. Không truy cập internal package/
Repository module khác; không business logic phức tạp trong Controller;
không vòng lặp dependency giữa module.

Common ưu tiên tái sử dụng: validation, pagination/sorting, API response,
exception handling, date/time, audit, WorkingContext, security context,
transaction utilities và utility kỹ thuật đã xác minh. Không tạo nhiều phiên
bản cùng utility; không sửa shared utility khi chưa đánh giá mọi module dùng nó.

Mỗi Use Case kiểm tra: authorization/permission; Group/Merchant/Store
isolation; ownership; input validation; domain invariants; transaction
boundary; concurrency/locking; idempotency khi nghiệp vụ yêu cầu; rollback/
error handling; query performance; audit trail. Không tin tenant ID client
cung cấp khi chưa xác minh WorkingContext. Không tạo permission/readiness/
trạng thái giả. Không đổi API contract/schema ngoài phạm vi phân công/điều phối.
Tiền tệ dùng BigDecimal, không float/double.
