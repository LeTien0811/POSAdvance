# GRP-05 — Thiết lập và kích hoạt chức năng

**Trạng thái:** nghiệp vụ APPROVED theo [TL-02 — Business Configuration & View Resolution](../../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md), CFG-Q02/03/05, CFG-R01/02/05. Mã UC mới dùng để tổ chức tài liệu; contract kỹ thuật cần khảo sát. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## 1. Mục đích nghiệp vụ

Group là nguồn duy nhất của tập Capability. Quản trị viên lựa chọn, thiết lập và kích hoạt chức năng theo nhu cầu; không tạo tập bật/tắt riêng cho Merchant/Store. Chức năng được chọn chưa đồng nghĩa đã có hiệu lực.

## 2. Ví dụ thực tế

Cô tạp hóa đang bán hàng muốn dùng kho. Người có quyền mở chức năng kho lần đầu, xem hướng dẫn nhập/xuất/kiểm kê, biểu mẫu, việc cần làm trong ngày, dữ liệu cần bổ sung và quy định áp dụng. Chỉ khi đủ điều kiện mới đưa kho vào sử dụng. Nhân viên vẫn bán hàng hợp lệ trong thời gian chuẩn bị, nhưng chưa được thực thi kho dù có Permission. Không khóa mời nhân viên chỉ vì kho chưa sẵn sàng.

## 3. Luồng hoạt động

1. Xác minh actor, WorkingContext, scope Group và quyền quản trị cấu hình.
2. Đọc cấu hình Group, lựa chọn chức năng và xác định phạm vi Merchant/Store bị ảnh hưởng; Activity/preset chỉ gợi ý.
3. Hiển thị hướng dẫn setup riêng theo chức năng: mục đích, quy trình, biểu mẫu, công việc hằng ngày, dữ liệu bắt buộc và quy định nếu áp dụng (nguồn chính thức, ngày ban hành/hiệu lực, đối tượng đã kiểm chứng).
4. Người có quyền bổ sung dữ liệu theo module sở hữu; cho tiếp tục setup chưa hoàn tất. Chức năng đơn giản không cần dữ liệu bổ sung có thể chỉ xác nhận.
5. Backend kiểm tra readiness và nghĩa vụ tại phạm vi thực tế, dependency thật sự; người quản lý xử lý ảnh hưởng trước khi kích hoạt.
6. Khi đủ điều kiện, kiểm tra lại quyền và điều kiện tại thời điểm ghi; kích hoạt cấu hình Group, ghi audit actor, trước/sau và thời điểm.
7. Phân giải lại View/Action theo trạng thái hiệu lực và quyền; không tự cấp Permission.

## 4. Business Rules

- Group sở hữu tập Capability duy nhất. Thiết lập dữ liệu Merchant/Store không phải ghi đè Capability.
- Setup cơ bản phải có ít nhất một chức năng sẵn sàng; phần nâng cao có thể setup sau. Mỗi chức năng chưa sẵn sàng chỉ cung cấp hướng dẫn cho người có quyền; không thực thi nghiệp vụ với cả Owner và Staff.
- Không khóa chức năng khác, mời nhân viên hoặc mở rộng nếu đủ điều kiện riêng. Không miễn nghĩa vụ bắt buộc.
- Không tự tạo tồn đầu kỳ, giao dịch, chứng từ hoặc xác nhận kết nối giả. Khi chuẩn bị chức năng mới, nghiệp vụ cũ hợp lệ tiếp tục; không fallback bỏ bước đã có hiệu lực.
- Không dùng setup để cấp quyền vượt scope. Không tạo Wizard Engine hoặc state machine chung chỉ vì có luồng setup.

## 5. Entity và phụ thuộc

Group sở hữu cấu hình Capability; module nghiệp vụ sở hữu dữ liệu và kiểm tra readiness của mình. Authorization, Membership, Merchant/Store và module nghiệp vụ giao tiếp qua contract công khai phù hợp, không ghi chéo repository. Biểu diễn lưu trữ, danh sách Capability và trạng thái vật lý chưa chốt.

## 6. API

Contract nghiệp vụ: truy vấn cấu hình, mở/tiếp tục setup, kiểm tra ảnh hưởng/điều kiện và xác nhận kích hoạt. Tận dụng API hiện có khi phù hợp; tên route, DTO, error code cần khảo sát, không coi là đã duyệt.

## 7. DTO

Input logic: chức năng được chọn, dữ liệu setup thuộc scope đã xác minh, xác nhận; output logic: kết quả kiểm tra điều kiện, lý do chưa sẵn sàng/hướng dẫn và cấu hình hiệu lực sau xác nhận. Không tin Group/scope hoặc trạng thái readiness do client khai.

## 8. Service và Repository

Group điều phối thay đổi tập Capability; module nghiệp vụ kiểm tra dữ liệu sở hữu. Kiểm tra lại khi ghi, giữ nhất quán và audit; thao tác ngoài DB phải có bằng chứng thành công theo contract riêng. Ưu tiên reuse, không thêm Entity nếu chưa có căn cứ.

## 9. Ngoại lệ và kiểm thử

Không quyền/sai nhánh: từ chối. Thiếu dữ liệu: hướng dẫn, không kích hoạt. Dependency lỗi: không giả thành công. Request lặp/race: không ghi trùng, không bỏ qua revalidation. Kiểm tra chức năng khác vẫn hoạt động; Staff có quyền nhưng chưa setup bị chặn; setup xong chỉ actor đủ quyền được dùng; Merchant/Store không bật/tắt riêng. Chưa chạy test.