# Decisions and dependencies

- **BLOCKED_DEPENDENCY:** PKG-02/03 phải cung cấp mô hình organization branch, MemberWorkingContext và các API kiểm tra/khóa tương ứng; không có fallback ALLOW.
- **REVIEW_REQUIRED:** Owner xác nhận trusted proxy/IP, bảo vệ CSRF khi nhận bearer qua cookie, chính sách fail-closed Redis và trải nghiệm khi Redis hỏng.
- **REVIEW_REQUIRED:** Chốt luồng cần Keycloak live verification, audience và hệ thống error code/trace ID thống nhất trước khi thay contract UI. Không tự khẳng định JWT claim là live state.
- **REVIEW_REQUIRED:** Khi tích hợp PKG-03, xác nhận mapping enum cũ BUSINESS sang GROUP; không tự đổi scope.
- Tài liệu mới ưu tiên hơn nhật ký cũ; mọi khác biệt về nghiệp vụ ngoài PKG-01 đưa về package tương ứng, không triển khai tại đây.
