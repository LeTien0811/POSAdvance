# MA TRẬN ĐỒNG BỘ UAT FRONTEND POS CANONICAL
## Bảng Ánh Xạ Nghiệm Thu Runtime POS Basic và Các Kiểm Tra Chuyên Sâu UI

- **Phiên bản:** Wave 1.4 Canonical UAT Matrix
- **Ngày lập:** 19/11/2026
- **Tác giả:** Angular / PrimeNG Frontend Lead
- **Nguyên tắc bất biến:**
  1. Bảo lưu 100% 17 mã case và mô tả gốc từ backend `RUNTIME_SMOKE_CASES.json` (S01 - S08, N01 - N09).
  2. Toàn bộ 17 Canonical Cases giữ nguyên trạng thái **NOT_RUN** cho đến khi môi trường disposable rỗng được Owner phê duyệt và cấp phát thực tế.
  3. Tuyệt đối không đánh đồng kết quả Unit Test (Vitest) với kết quả kiểm thử Runtime UAT.
  4. Các kiểm tra riêng của tầng Frontend (Contract Drift, DOM Sanitization, CSS Print, Session Switching...) được định danh độc lập theo mã `UI-01` đến `UI-08`.
  5. Tuân thủ nghiêm ngặt quy tắc: **0 ký tự em-dash (U+2014)** trong toàn bộ tài liệu.

---

## 1. TỔNG HỢP PHẠM VI NGHIỆM THU

- **Tổng số Canonical Backend Cases (Chuẩn SSOT):** **17 cases** (8 Happy Path `S01 - S08` + 9 Negative `N01 - N09`).
  - Trạng thái Runtime: **17/17 NOT_RUN** (Chờ môi trường disposable).
- **Tổng số Additional UI Checks (Kiểm tra giao diện Frontend):** **8 checks** (`UI-01` đến `UI-08`).
  - Trạng thái kiểm chứng mã nguồn & Unit Tests: **8/8 PASSED IN CODE & TESTS** (Đã kiểm chứng bằng 273 tests Vitest, chờ xác nhận tương tác tại runtime).

---

## 2. BẢNG ÁNH XẠ 17 CANONICAL CASES (BACKEND SSOT MAPPING)

| Mã Canonical | Tên Case Chuẩn (Backend Title) | Thao Tác UI & Tuyến Đường (Route / UI Action) | API Endpoint & Giao Thức Backend | Actor & Quyền Hạn Tương Ứng | Kết Quả Kỳ Vọng Tại Giao Diện & Backend | Trạng Thái Runtime |
|---|---|---|---|---|---|---|
| **S01** | Login and context | `/login` -> Chọn Merchant -> Chọn Store A trên Navbar | BFF `/oauth2/authorization/keycloak` + `GET /api/v1/merchants/onboarding` + `GET /api/v1/authorization/context?storeId=storeA` | Cashier A (Token Keycloak hợp lệ) | Navbar nạp đúng Store A; Sidebar chỉ hiển thị mục có quyền; không lưu token giả trong localStorage; session BFF an toàn | **NOT_RUN** |
| **S02** | Product and authoritative price | `/dashboard/orders/create` (Tab Danh mục sản phẩm) | `GET /api/v1/product-management/products?view=STORE&storeId=storeA&sellableOnly=true` | Cashier A (`ORDER_CREATE`, `PRODUCT.READ`, `PRICING.READ`) | Hiển thị danh sách sản phẩm ACTIVE; giá niêm yết 16.000 VND từ server; không tự suy đoán thuế | **NOT_RUN** |
| **S03** | Opening receipt | `/dashboard/products/inventory/receipt` -> Nút "Tạo phiếu nhập" -> Bấm "Xác nhận nhập kho" | `POST /api/v1/catalog/stock-receipts` sau đó `POST /api/v1/catalog/stock-receipts/{id}/post` | Setup Operator / Quản lý (`INVENTORY_RECEIPT_CREATE`, `INVENTORY_RECEIPT_POST`) | Phiếu nhập POSTED thành công; số lượng 5, giá vốn 10.000 VND; backend tăng tồn kho từ 0 lên 5 đơn vị | **NOT_RUN** |
| **S04** | Create own CASH Order | `/dashboard/orders/create` -> Chọn 2 sản phẩm -> Bấm "Thanh toán" | `POST /api/v1/orders` (Header: `Idempotency-Key: UUIDv4`, Body: `{storeId: storeA, paymentMethod: 'CASH', items: [{variantId, quantity: 2}]}`) | Cashier A (`ORDER_CREATE`) | Order DTO trả về status `AWAITING_PAYMENT`, tổng tiền 32.000 VND; backend trừ tồn từ 5 xuống 3 và ghi 1 movement SALE -2 | **NOT_RUN** |
| **S05** | Confirm own CASH | `/dashboard/orders/create` -> Bấm "Xác nhận đã nhận tiền mặt" | `POST /api/v1/orders/{id}/confirm-direct-payment` (Body: `{"paymentMethod": "CASH"}`) | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`, creator=CashierA) | Nút loading -> Order chuyển `PAID`; backend tạo 1 payment record CASH SUCCESS 32.000 VND; tồn kho giữ nguyên 3, không sinh SALE lần hai | **NOT_RUN** |
| **S06** | Read own status | `/dashboard/orders/create` -> Bấm "Kiểm tra trạng thái" | `GET /api/v1/orders/{id}/own-payment-status` (Header: `Cache-Control: no-store`) | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`) | Nhận raw DTO, hiển thị badge `PAID`, `evidenceSource: PERSISTED_ORDER`, chuỗi decimal 32.000 VND; không có thao tác ghi DB | **NOT_RUN** |
| **S07** | Own receipt and preview | `/dashboard/orders/create` -> Bấm "In phiếu bán hàng" -> Modal xem trước | `GET /api/v1/orders/{id}/own-receipt` | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`, Order PAID + CASH) | Nhận raw DTO; modal hiển thị đúng snapshot mặt hàng, giá bán, cảnh báo; không tính lại thuế hay reprice; không ghi DB | **NOT_RUN** |
| **S08** | New Sale | `/dashboard/orders/create` -> Bấm "Giao dịch mới" (sau khi đơn cũ hoàn tất) | Thao tác cục bộ UI (Reset Cart & PosAttempt Signal) | Cashier A | Dọn sạch giỏ hàng và liên kết đơn cũ; form trở về rỗng 0 VND; tuyệt đối không gọi API tạo đơn hay thanh toán nào | **NOT_RUN** |
| **N01** | Colleague confirmation | Cashier A mở đơn do Colleague B tạo -> Bấm "Xác nhận đã nhận tiền mặt" | `POST /api/v1/orders/{id}/confirm-direct-payment` | Cashier A (`creator !== CashierA`) | Nút xác nhận bị khóa kèm tooltip "Đơn hàng được tạo bởi nhân viên khác"; nếu gọi API, backend trả HTTP 403 Forbidden | **NOT_RUN** |
| **N02** | Unauthorized Store | Cashier A cố tình truy cập tài nguyên hoặc tạo đơn tại Store B | Bất kỳ request nào gửi `storeId=storeB` | Cashier A (chỉ được phân công Store A) | Dropdown chi nhánh chặn Store B; nếu can thiệp gọi API, backend trả HTTP 403 Forbidden; không lộ metadata Store B | **NOT_RUN** |
| **N03** | Missing OWN | Cashier B (chỉ có quyền `ORDER_CREATE`, không có `ORDER_PAYMENT_CONFIRM_OWN`) tạo đơn và xem nút xác nhận | `POST /api/v1/orders/{id}/confirm-direct-payment` | Cashier B (`ORDER_CREATE` only) | Nút xác nhận bị khóa kèm badge "Chờ cấp quyền duyệt đơn"; nếu gọi API, backend trả HTTP 403 trước khi ghi nhận tiền tệ | **NOT_RUN** |
| **N04** | Duplicate confirm and create replay | Bấm liên tiếp nút Tạo đơn (Double-click) hoặc gửi lặp request xác nhận | `POST /api/v1/orders` (cùng Idempotency-Key) hoặc lặp `POST confirm-direct-payment` | Cashier A | Nút chuyển disabled + spinner ngay click đầu; Create replay trả đúng Order cũ; Confirm replay trả HTTP 400 vì đơn đã PAID | **NOT_RUN** |
| **N05** | Real transport timeout | Mô phỏng đứt cáp mạng hoặc proxy timeout khi đang gửi request xác nhận | `POST /api/v1/orders/{id}/confirm-direct-payment` bị rớt mạng hoặc 504 | Cashier A | UI chuyển sang trạng thái UNKNOWN; hiển thị cảnh báo không tự ý gửi lại tiền; bấm "Kiểm tra trạng thái" để đối soát qua backend | **NOT_RUN** |
| **N06** | Insufficient stock | Đặt mua số lượng hàng (ví dụ: 10 sp) lớn hơn tồn kho thực tế (3 sp) -> Bấm Thanh toán | `POST /api/v1/orders` | Cashier A | Backend trả HTTP 400 Insufficient Stock; UI hiển thị lỗi thiếu tồn kho; giỏ hàng giữ nguyên; không tạo đơn hay movement SALE | **NOT_RUN** |
| **N07** | Receipt before PAID | Mở xem hóa đơn của đơn hàng đang ở trạng thái `AWAITING_PAYMENT` | `GET /api/v1/orders/{id}/own-receipt` | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`) | Backend trả HTTP 409 Conflict; nút in bị vô hiệu hóa; UI báo rõ đơn phải ở trạng thái PAID + CASH mới được in phiếu | **NOT_RUN** |
| **N08** | Transfer wrong Store/action | Thao tác Xuất kho tại Store đích hoặc Nhận kho tại Store nguồn | `POST /api/v1/catalog/stock-transfers/{id}/dispatch` hoặc `receive` sai chi nhánh | Staff chuyển kho | UI ẩn hoặc vô hiệu hóa nút hành động sai chi nhánh; backend trả HTTP 403 Forbidden; không sinh phiếu hay đổi tồn kho | **NOT_RUN** |
| **N09** | Unauthenticated | Gửi request khi token hết hạn hoặc chưa đăng nhập BFF | `GET /api/v1/orders/{id}/own-payment-status` không có session | Bất kỳ Actor | Backend/BFF trả HTTP 401 Unauthorized; UI không bị crash JSON, chuyển hướng về trang đăng nhập an toàn | **NOT_RUN** |

---

## 3. BẢNG KIỂM TRA CHUYÊN SÂU TẦNG GIAO DIỆN (ADDITIONAL UI CHECKS)

Các kiểm tra này đánh giá riêng biệt độ bền vững, tính an toàn thông tin và trải nghiệm người dùng của Frontend Angular:

| Mã UI | Tên Kiểm Tra Giao Diện | Thành Phần Mã Nguồn (Code Component) | Mục Tiêu & Cơ Chế Kiểm Tra | Bằng Chứng Kiểm Thử Đã Đạt (Unit Tests) |
|---|---|---|---|---|
| **UI-01** | Contract Drift Detection | `order.service.ts`, `order-receipt.service.ts` | Từ chối tuyệt đối payload bị bọc `{data: ...}` hoặc sai lệch cấu trúc DTO; ném lỗi `CONTRACT_DRIFT_DETECTED` để ngăn che giấu lỗi API. | `order-receipt.service.spec.ts` (8/8 tests)<br>`order.service.spec.ts` (6/6 tests) |
| **UI-02** | Deep DOM Sanitization for Printing | `receipt-print.service.ts` | Loại bỏ thẻ nguy hiểm (`<script>`, `<svg>`, `<math>`, `<iframe>`, `<object>`), xóa mọi thuộc tính `on*`, URL `javascript:`, và style chứa `url()`. | `receipt-print.service.spec.ts` (8/8 tests) |
| **UI-03** | Content Security Policy & Sandbox | `receipt-print.service.ts` | Thiết lập CSP `<meta>` với `script-src 'none'` và thuộc tính iframe `sandbox="allow-modals allow-same-origin"`. | `receipt-print.service.spec.ts` (8/8 tests) |
| **UI-04** | Context & Store Switching Guard | `order-create.page.ts`, `store-context.service.ts` | Khi thu ngân đổi chi nhánh hoặc đổi tài khoản, giỏ hàng, attempt session và danh sách đơn tạm giữ được dọn sạch để tránh rò rỉ chéo. | `order-create.page.spec.ts` (34/34 tests) |
| **UI-05** | Server-side Cancellation Warning | `order-create.page.html` | Hiển thị banner cảnh báo nguy hiểm khi đơn hàng bị hủy trên máy chủ (`CANCELLED`); ngăn chặn hoàn toàn nút xác nhận tiền mặt. | `order-create.page.spec.ts` (34/34 tests) |
| **UI-06** | Parked Order Status Guard | `order-create.page.ts`, `order-create.page.html` | Chặn ngay lập tức hành động "Mở lại" (Resume) đối với các đơn tạm giữ có trạng thái không phải `AWAITING_PAYMENT` (PAID, CANCELLED, FAILED). | `order-create.page.spec.ts` (34/34 tests) |
| **UI-07** | Date & Timezone Precision | `order-receipt.component.ts` | Định dạng chuỗi `soldAt` (Java LocalDateTime không offset) trực tiếp ngày/tháng/năm giờ:phút; không tự ý gắn 'Z' hay diễn giải thành UTC làm lệch giờ bán. | `order-receipt.component.spec.ts` (16/16 tests) |
| **UI-08** | Currency Code Nullability | `order-detail.page.html`, `order-create.page.html` | Không tự ý gán VND khi `currencyCode` là `null`; hiển thị rõ thông tin "(chưa lưu đơn vị tiền tệ)" theo đúng dữ liệu snapshot backend. | `order-create.page.spec.ts` (34/34 tests) |

---

## 4. TIÊU CHÍ CHUYỂN TRẠNG THÁI RUNTIME (TRANSITION CRITERIA)

Một Canonical Case chỉ được phép chuyển từ `NOT_RUN` sang `PASS` khi:
1. Đã được thực hiện trực tiếp trên môi trường Disposable được cấp phép chính thức bởi Owner và Backend Lead.
2. Có log HTTP trao đổi thực tế từ Browser DevTools / Gateway proxy.
3. Có kết quả đối soát trực tiếp trong cơ sở dữ liệu PostgreSQL (kiểm tra bảng `orders`, `payment`, `inventory_movement`, `inventory_balance`).
4. Không có bất kỳ mock/fixture/fake data nào can thiệp trong luồng chạy.
