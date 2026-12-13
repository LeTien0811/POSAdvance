# Coding Rules

## Nguyên tắc chung
- Ưu tiên cấu trúc hiện có nếu không có lý do rõ ràng để thay đổi.
- Không tự ý nâng cấp framework hoặc đổi kiến trúc.
- Không hard-code mật khẩu, token hoặc thông tin nhạy cảm.
- Không báo test thành công nếu chưa chạy và kiểm tra kết quả.

## Java và Spring Boot
- Xác minh phiên bản Java, Spring Boot và thư viện từ build file.
- Ưu tiên constructor injection nếu phù hợp với cấu trúc hiện tại.
- Phân biệt API DTO và JPA entity khi phù hợp.
- Kiểm tra validation, xử lý exception và ranh giới transaction.
- Viết hoặc cập nhật test cho logic quan trọng.

## Quy ước tên và package
Chờ Manager cùng người dùng thống nhất dựa trên source code.

## Logging và xử lý lỗi
Chưa thống nhất chi tiết.

## Kiểm thử
Dùng công cụ test hiện có trong dự án.
