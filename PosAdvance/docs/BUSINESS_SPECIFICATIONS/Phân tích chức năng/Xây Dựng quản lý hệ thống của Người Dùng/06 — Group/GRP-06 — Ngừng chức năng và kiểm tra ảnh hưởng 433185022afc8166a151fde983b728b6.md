# GRP-06 — Ngừng chức năng và kiểm tra ảnh hưởng

**Trạng thái:** nghiệp vụ APPROVED theo [TL-02 — Business Configuration & View Resolution](../../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md), CFG-Q02/04/05, CFG-R01/R05. Contract kỹ thuật cần khảo sát. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

## 1. Mục đích nghiệp vụ

Ngừng một Capability của Group an toàn, không làm mất dữ liệu hoặc bỏ nghĩa vụ nghiệp vụ; khác với đình chỉ toàn Group.

## 2. Ví dụ thực tế

Group muốn ngừng quản lý kho khi còn phiếu xuất đang xử lý. Backend chặn và chỉ rõ nghĩa vụ cần hoàn tất. Sau khi xử lý hợp lệ, người có quyền xác nhận tắt; lịch sử kho vẫn được giữ và xem/xuất theo quyền.

## 3. Luồng hoạt động

1. Xác minh actor, Group và Permission quản trị.
2. Xác định chức năng muốn ngừng, kiểm tra ảnh hưởng toàn bộ Merchant/Store và dependency thực tế qua module sở hữu.
3. Nếu còn nghĩa vụ, trả lý do và hướng dẫn xử lý; không ghi thay đổi cấu hình.
4. Người quản lý hoàn tất hoặc xử lý nghĩa vụ hợp lệ, yêu cầu lại.
5. Backend kiểm tra lại điều kiện khi ghi để tránh race với nghiệp vụ phát sinh; xác nhận tắt nếu hợp lệ, audit trước/sau, người thực hiện, thời điểm.
6. Cập nhật View/Action: không tạo nghiệp vụ mới thuộc chức năng đã tắt, giữ truy cập lịch sử hợp lệ.
7. Khi cần bật lại, thực hiện GRP-05 và kiểm tra readiness hiện hành.

## 4. Business Rules

Chặn tắt khi còn nghĩa vụ chưa giải quyết; V1 không tạo engine winding-down chung. Không xóa lịch sử, không ghi đè giao dịch cũ, không bỏ nghĩa vụ đã phát sinh. Hoàn tiền/điều chỉnh chứng từ cũ sau khi tắt xử lý theo quy tắc module tương ứng. Không miễn nghĩa vụ pháp luật. Không tự đình chỉ tất cả Member hoặc Group khi tắt chức năng. Người có quyền vẫn xem/xuất lịch sử theo scope. Điều kiện chặn cụ thể thuộc từng module, không suy mọi khoản tồn đều chặn giống nhau.

## 5. Entity và phụ thuộc

Group và cấu hình Capability; Membership/Authorization; module nghiệp vụ kiểm tra nghĩa vụ theo ownership. Không ghi chéo dữ liệu module.

## 6. API

Contract logic: kiểm tra tác động và xác nhận ngừng. Route/error code chưa chốt; tận dụng source phù hợp.

## 7. DTO

Input: chức năng muốn ngừng và xác nhận; output: khả năng ngừng, lý do/ảnh hưởng hợp lệ trong phạm vi quyền, kết quả thay đổi. Không tin kết quả precheck hoặc scope client cung cấp.

## 8. Service và Repository

Kiểm tra quyền, nghĩa vụ và cạnh tranh tại thời điểm thay đổi cấu hình; audit nhất quán. Cơ chế khóa, revision và bằng chứng cấu hình áp dụng chờ khảo sát theo module. Không tự đặt schema.

## 9. Ngoại lệ và kiểm thử

Sai quyền/scope bị chặn; còn nghĩa vụ bị chặn; lỗi dependency không giả thành công; race với nghiệp vụ mới phải bảo toàn invariant; tắt không xóa lịch sử, không khóa chức năng không liên quan; bật lại cần setup hợp lệ. Chưa chạy test.