# Integration readiness

- Group selection source kết nối API và UI cho Group đã tồn tại. GROUP_DIRECTORY đọc lựa chọn, GROUP_MANAGEMENT ghi trong transaction. Action EDIT_CAPABILITY_SELECTION chỉ là capability hiển thị của màn hình này. Tên mã lưu lựa chọn được áp dụng đồng nhất ở DB, Java và TypeScript.
- Merchant Setup Wizard hiện vẫn chạy flow nguồn cũ. Chuyển sang Group-first cần transaction tạo Group, Merchant/Store và binding, Group Owner WorkingContext/History, cấu hình đã xác nhận và retry. Chưa có bằng chứng khả dụng của ít nhất một chức năng đúng nghiệp vụ nên chưa cutover route.
- Không có read model readiness theo branch hoặc invariant chống race với nghĩa vụ module khi tắt. Không mở quyền vận hành dựa trên bảng lựa chọn.
- Overview và route dashboard còn dùng contract quyền cũ. Backend Group Capability Selection đã tự kiểm tra IAM context, scope và permission trước khi ghi. Domain commands chưa dùng kết quả View/Action như input phân quyền.
- Xác minh tĩnh thôi. Trước nghiệm thu source, đối chiếu target schema, migration baseline, cấu hình Flyway, seed Role Group, GET/PUT, workspace switching, access deny, rollback và retry trên môi trường được Owner duyệt.
