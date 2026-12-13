# PRD-06 — Thiết lập tracking và phân loại tài sản

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Thiết lập tracking và phân loại tài sản. Actor có quyền thực hiện setup theo Group; xác định loại hàng, tracking hợp lệ, dữ liệu đầu kỳ và loại tài sản cần thiết; Inventory xác nhận readiness; chuyển mục đích bằng Stock/Accounting có chứng cứ.

**Tác nhân:** Group/Merchant actor có quyền setup; Store actor bổ sung dữ liệu đúng scope nếu được giao.

## 2. Ví dụ thực tế

Cửa hàng bật kho cho hàng hóa; công thay nhớt vẫn không tồn; nhớt chuyển sang pha chế có chứng từ.

## 3. Luồng hoạt động

1. Đọc cấu hình Group và Product kind; xác minh quyền setup và chuẩn hệ thống.
2. Xác định tracking áp dụng, loại tài sản nếu nghiệp vụ cần; không cho Store tự bỏ tracking bắt buộc.
3. Thu dữ liệu đầu kỳ, lot/quy cách và chứng cứ qua STK-01/Inventory; không suy tồn từ Order cũ.
4. Kiểm tra readiness, nghĩa vụ và kỳ; chỉ xác nhận hiệu lực khi điều kiện đủ, audit.
5. Nếu chuyển mục đích tài sản sau giao dịch, gọi Stock/Accounting xử lý chứng từ, không chỉnh loại lịch sử từ master.

## 4. Business Rules

PRD-BR-03/05/06; INV-BR-01/08; ACC-BR-04/08; chức năng chưa ready không được dùng.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** Actor có quyền thực hiện setup theo Group; xác định loại hàng, tracking hợp lệ, dữ liệu đầu kỳ và loại tài sản cần thiết; Inventory xác nhận readiness; chuyển mục đích bằng Stock/Accounting có chứng cứ. Không thay đổi giá vốn hoặc dữ liệu posted từ master. Test dịch vụ không tồn, Store không override, thiếu dữ liệu bắt buộc chặn hiệu lực.

## 5. Entity và phụ thuộc

Product tracking/purpose, Group Capability, Inventory balance/lot, Stock opening/conversion evidence, Accounting mapping.

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

precheckTrackingSetup / confirmTrackingSetup. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | productId, tracking selection, asset purpose nếu cần, expectedVersion, opening/evidence refs |
| Output | tracking policy, readiness, blockers, audit/version |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

Product service xác minh policy; Group sở hữu capability; Inventory/Stock sở hữu opening; Accounting mapping riêng; không tạo movement giả, không ghi chéo.

## 9. Ngoại lệ và kiểm thử

TRACKING_NOT_ALLOWED; SETUP_INCOMPLETE; OBLIGATIONS_PENDING; INVALID_ASSET_PURPOSE. Test SERVICE không tồn; thiếu opening chặn ready; Store override bị từ chối; chuyển mục đích giữ chứng cứ.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.