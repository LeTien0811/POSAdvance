# AUTH-11 — Phân giải View và Action

**Trạng thái:** nghiệp vụ APPROVED theo [TL-02 — Business Configuration & View Resolution](../../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md), CFG-Q06/07 và CFG-R02/03/04/05. Mã UC dùng để tổ chức tài liệu; không đồng nghĩa Entity/API mới. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## 1. Mục đích nghiệp vụ

Backend xác định màn hình và thao tác UI được phép theo identity, WorkingContext, scope, Permission, Capability Group và readiness. Frontend chỉ trình bày, không tự phân giải quyền từ mã Permission.

## 2. Ví dụ thực tế

Staff chỉ được xem sản phẩm: backend trả View danh sách sản phẩm và Action xem, không trả tạo/sửa. Staff có quyền kho nhưng kho chưa setup: không trả Action nghiệp vụ kho; quản trị viên có quyền setup được hướng dẫn. Request trực tiếp vẫn bị từ chối nếu không đủ điều kiện.

## 3. Luồng hoạt động

1. Xác thực request, phân giải Member, WorkingContext, kỳ làm việc, Role, trạng thái và nhánh Group/Merchant/Store.
2. Kiểm tra Permission và scope thực tế; lấy tập Capability duy nhất từ Group và điều kiện readiness của module trong phạm vi tương ứng.
3. Backend phân giải View và Action hợp lệ. Chức năng được chọn nhưng chưa setup chỉ hiển thị hướng dẫn cho người có quyền; không tự cấp thêm Permission.
4. Trả kết quả hiển thị; UI ánh xạ route/component và nút đã có. Không trả danh sách Permission nội bộ trong session/Overview.
5. Khi đổi workspace, cấu hình/quyền thay đổi hoặc request bị từ chối, UI tải lại View phù hợp.
6. Khi người dùng thực hiện command, backend xác minh lại identity, quyền, scope, Capability, readiness và điều kiện nghiệp vụ; không tin View/Action lưu ở UI.

## 4. Business Rules

- Capability + readiness + Permission + scope hợp lệ là các điều kiện khác nhau. Thiếu một điều kiện thì không thực thi nghiệp vụ mới liên quan.
- View/Action không phải quyền độc lập hoặc bằng chứng authorization. Không dùng action do client gửi để bỏ kiểm tra tài nguyên.
- UI quản trị Role chỉ tên/mô tả Permission có thể quản lý, không code/id nội bộ; theo AUTH-08.
- Giữ RBAC và quy tắc INACTIVE đối với thay đổi quyền/phạm vi có kế hoạch; khóa khẩn cấp không trì hoãn. Không tự khóa toàn Group khi đổi Capability.
- Chức năng khác đang sẵn sàng vẫn sử dụng bình thường; lịch sử và nghĩa vụ đã phát sinh xử lý theo module.
- Nhớ chức năng gần nhất 20–30 phút chỉ phục vụ UX, không phải TTL của quyền. Không bắt buộc polling/WebSocket hoặc UI schema động.

## 5. Entity và phụ thuộc

Authorization và Membership cung cấp thông tin quyền/actor; Group cung cấp Capability; module nghiệp vụ cung cấp readiness. View/Action là projection logic, không mặc định cần Entity mới. Vị trí triển khai contract cần khảo sát source để tránh dependency vòng.

## 6. API

Contract truy vấn View/Action của workspace đã xác minh; tái sử dụng session/Overview API nếu phù hợp. Không chốt route hoặc DTO vật lý lúc này.

## 7. DTO

Output logic: danh sách View, Action cho phép theo View, hướng dẫn setup hợp lệ nếu cần; không danh sách code/id Permission nội bộ. Định danh View/Action dùng cho UI, không đồng nghĩa Permission. Input scope cần xác minh ở backend.

## 8. Service và Repository

Ưu tiên resolver/contract hiện hữu, không tự tạo engine. Backend command vẫn kiểm tra authorization qua AUTH-10 và điều kiện nghiệp vụ của module. Không tin cache UI; dependency lỗi fail closed.

## 9. Ngoại lệ và kiểm thử

Kiểm tra có View nhưng không Action sửa; có Permission nhưng chưa setup; bật chức năng không tự cấp quyền; sai nhánh; Member INACTIVE; View cũ sau thu hồi quyền; lỗi lấy cấu hình; chỉ người có quyền thấy setup; UI không nhận mã/id Permission nội bộ. Chưa chạy test.
## Bổ sung IAM-RBAC-02 ngày 13/12/2026

**APPROVED — IMPLEMENTATION_PENDING.** D04/D06/D08. View/Action từ quyền và context đã xác minh. Account classification và IAM role không cấp quyền command.

[Đặc tả triển khai](../../../../../../../06_TASK_MANAGEMENT/TASK_REPORTS/IAM-RBAC-02/12_FRONTEND_INTEGRATION_CONTRACT.md)
