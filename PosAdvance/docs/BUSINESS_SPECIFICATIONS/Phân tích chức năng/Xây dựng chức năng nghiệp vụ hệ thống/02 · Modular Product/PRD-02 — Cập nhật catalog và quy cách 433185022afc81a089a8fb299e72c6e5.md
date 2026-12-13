# PRD-02 — Cập nhật catalog và quy cách

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Cập nhật catalog và quy cách. Actor có quyền; tải version; sửa metadata hợp lệ, không đổi ownership.

**Tác nhân:** Group/Merchant actor có quyền sửa catalog.

## 2. Ví dụ thực tế

Thùng 24 chai hết lô cũ, chủ cửa hàng tạo quy cách 30 chai với giá mới; hóa đơn lô 24 giữ nguyên.

## 3. Luồng hoạt động

1. Đọc Product đúng Merchant và version; hiển thị dữ liệu có thể chỉnh.
2. Phân biệt metadata thường, đổi Category, giá, quy cách và thay đổi tracking; điều hướng đúng chức năng sở hữu.
3. Validate quyền, code/barcode unique, hệ số dương, dữ liệu lot/quy cách cũ và hiệu lực; không đổi owner/baseUnit đã sử dụng.
4. Cập nhật metadata; gọi CAT-06 nếu đổi Category, PRI-02 nếu đổi giá; tạo quy cách/hiệu lực mới, giữ snapshot cũ.
5. Recheck khi ghi, audit trước/sau, trả version mới; conflict trả lý do và cho tải lại, không ghi đè.

## 4. Business Rules

PRD-BR-01/02/04/05/06; lịch sử không hồi tố. Không đổi hệ số đã dùng; đồng tồn chỉ khi phân biệt rõ quy cách.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** Actor có quyền; tải version; sửa metadata hợp lệ, không đổi ownership. Thay Category qua CAT-06; thay giá qua Pricing. Thêm quy cách mới hoặc hiệu lực mới, kiểm tra lot cũ, giữ snapshot; không chỉnh hệ số lịch sử. Lỗi stale version, scope, barcode trùng hoặc lô chưa xử lý: từ chối, nêu lý do. Test thùng 24/30, không làm tăng tồn giả.

## 5. Entity và phụ thuộc

Product, ProductUnit/version; Category assignment, PriceEntry, Inventory lot/readiness qua API.

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

updateProduct / addUnitRevision. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | productId, expectedVersion, metadata changes; unit, factor, barcode, effectiveFrom nếu thêm quy cách; category/price theo contract module |
| Output | product projection, unit revisions, impact/validation reason, version |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

Product service quản lý metadata/đơn vị; kiểm tra lot qua Inventory; module sở hữu tự ghi dữ liệu; khóa và recheck trước commit.

## 9. Ngoại lệ và kiểm thử

VERSION_CONFLICT; UNIT_IN_USE; BARCODE_CONFLICT; CATEGORY_INVALID; LOT_NOT_RESOLVED. Test thùng 24/30 không tự tăng tồn; order cũ giữ factor; không đổi owner; request cạnh tranh không overwrite.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.