# Quyết định thực sự cần chốt

1. **Business / security — delegation:** Tài liệu mới yêu cầu không cấp vượt thẩm quyền nhưng chưa có matrix. Quyết định cũ cho phép quản lý cấp permission cùng scope dù không sở hữu. Xác định chính xác authority được phép, bao gồm initial/custom role và Owner. Trong khi chờ, create/copy Role trả 503.
2. **Business — slot PENDING:** thời điểm cấm lời mời/tiếp nhận khi đã có PENDING/WORKING và cách xử lý nhiều PENDING chưa chốt; không tự cấp quyền.
3. **Business — Group Owner:** chọn initial Group Owner Role và điều kiện chuyển kỳ Owner/ownership; nếu seed không có không tạo quyền giả.
4. **Business / migration:** quy tắc phân giải provenance Store, nhiều công việc hoặc Role WORKING, lịch sử và owner role cũ không đủ evidence; phải có dữ liệu kiểm kê và kế hoạch đối soát.
5. **Deployment:** bảo vệ CSRF khi nhận bearer cookie; trust proxy, Redis outage, JWT audience và Keycloak admin URL/realm, timeout/availability. Không sửa cấu hình môi trường trong task.
