# API Contracts cần cung cấp để tích hợp thật (Foundation -> Integration)

Nguyên tắc: app chưa gọi endpoint nghiệp vụ nào ngoài contract Gateway đã
có trong source (`/oauth2/authorization/keycloak`, `POST /api/v1/auth/logout`).
Mỗi mục dưới đây cần: method + path, request/response DTO, error contract,
permission/View-Action, WorkingContext (Group/Merchant/Store), pagination,
idempotency cho lệnh ghi tiền/tồn kho.

## A. Authentication & Session (P0)
- A1. Mobile callback + đổi one-time code lấy session cookie BFF
  (endpoint, TTL code, ràng buộc state/PKCE, response Set-Cookie).
- A2. `GET /api/v1/me` bản mobile: DTO session, workspace choices,
  sessionStatus, activeMerchant/Store (web đang dùng; cần xác nhận
  dùng chung hay bản riêng).
- A3. Chọn/đổi WorkingContext (Group/Merchant/Store): endpoint + cách
  truyền context (header/cookie/body), không tin tenant id từ client.
- A4. View/Action projection cho mobile: danh sách feature/action được
  phép theo workspace để app lọc navigation (map sang feature id).
- A5. Logout + session expiry/renew, hành vi 401/403 chuẩn.

## B. Dashboard (P0)
- B1. Tổng quan: doanh thu ngày, số đơn, cảnh báo tồn kho, chuỗi 7 ngày;
  múi giờ tính ngày, tiền tệ, làm tròn.

## C. POS & Order (P0)
- C1. Danh mục sản phẩm bán tại quầy theo Store (giá hiệu lực, tồn khả dụng).
- C2. Tạo đơn/checkout: payload, snapshot giá/khuyến mãi/thuế, idempotency key.
- C3. Thanh toán: tiền mặt/chuyển khoản/PayOS/Casso, trạng thái, webhook/reconcile.
- C4. Danh sách/chi tiết đơn, huỷ đơn, đổi trả/hoàn tiền.

## D. Product, Category, Pricing (P1)
- D1. Danh sách/chi tiết/tạo/sửa/ngừng bán sản phẩm; SKU/barcode; VAT.
- D2. Danh mục; giá bán/khuyến mãi theo Merchant/Store.

## E. Inventory & Stock (P1)
- E1. Tồn kho theo Store (onHand/reserved/available), nhập kho, điều chuyển,
  kiểm kê; quy tắc available và giữ hàng.

## F. Finance, Accounting, Tax (P1)
- F1. Dòng tiền, ca tiền mặt, đối soát, tài khoản/thiết bị POS.
- F2. Sổ cái, hồ sơ thuế, dữ liệu thuế nháp, hoá đơn điện tử.

## G. Organization & IAM (P1)
- G1. Cửa hàng, nhân viên, lời mời, vai trò/phân quyền, chính sách vận hành.
- G2. Hồ sơ doanh nghiệp/cài đặt Merchant, chỉ tiêu KPI, việc cần xử lý.

## H. AI Assistant (P2)
- H1. Tạo request async, trạng thái, citation/evidence, lịch sử hội thoại,
  trạng thái sẵn sàng của model (READY/BUSY/OFFLINE...).

## I. Hạ tầng chung
- I1. Base URL Gateway theo môi trường (dev/staging/prod), CORS không áp
  dụng native nhưng cần TLS/cert, versioning, rate limit.
- I2. Error envelope chuẩn (code/message/field errors), trace id.
- I3. Upload ảnh/file nếu có (multipart, giới hạn dung lượng).
- I4. Push notification (FCM) nếu cần: đăng ký device token contract.
