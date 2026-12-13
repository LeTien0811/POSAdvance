# BÁO CÁO TÍCH HỢP FRONTEND WAVE 1.2
## POSADVANCE: Frontend Integration Preparation & Basic Workflow Verification

- **Vai trò:** Angular / PrimeNG Frontend Lead.
- **Ngày thực hiện:** 18/11/2026.
- **Dự án:** FINPOS (Financial POS System) | Nền tảng PosAdvance (`fintech-dashboard`).
- **Trạng thái kỹ thuật:**
  - Angular Unit Tests: **40/40 test suites passed, 258/258 tests passed** (0 fail, 0 error).
  - Production Build: `npm run build` **hoàn tất thành công (Exit Code 0)**.
  - Runtime Smoke Tests: **17/17 cases ở trạng thái PLANNED / NOT_RUN** (chờ môi trường disposable và synthetic data được Owner phê duyệt).
  - Tuân thủ quy tắc SSOT & Em-dash: **0 ký tự em-dash (U+2014)** trong toàn bộ mã nguồn, template, test và tài liệu báo cáo.

---

## 1. BÁO CÁO PREFLIGHT READING & KHẢO SÁT SSOT

Thực hiện nghiêm ngặt quy trình Preflight Reading bắt buộc theo quy định dự án:

### A. Tài liệu & Báo cáo đã đọc và đối chiếu
1. `WAVE_1_1_FRONTEND_REPORT.md`: Báo cáo tích hợp Wave 1.1 của Frontend, bao gồm kết nối 2 endpoint OWN (`/own-payment-status`, `/own-receipt`), phân định lỗi 401/403/404/409/500 và bảo toàn chuỗi decimal.
2. `WAVE_1_0B_OWN_API_CONTRACT.md`: Hợp đồng kỹ thuật candidate do Codex ban hành (GET raw DTO, Cache-Control: no-store, không có `data` wrapper, chỉ áp dụng PAID + CASH cho own-receipt).
3. `WAVE_1_1_BACKEND_REPORT.md`: Báo cáo trạng thái 31 file candidate của Codex, kiểm tra drift 952 baseline files và phân tích 3 Safety Policy failures (SP-01, SP-02, SP-03).
4. `RUNTIME_SMOKE_PLAN.md` & `RUNTIME_SMOKE_CASES.json`: Đặc tả 17 kịch bản kiểm thử runtime smoke (S01-S08, N01-N09) và điều kiện môi trường disposable rỗng.
5. Notion "Tập Trung Tiến Độ": Kiểm tra trạng thái phê duyệt của Owner (Codex đang tích hợp 31 file vào backend main).
6. Quy chuẩn kiến trúc & 4 Project Skills:
   - `@docs/ai/00-project-overview.md`
   - `@docs/ai/02-dashboard-ui-specification.md`
   - `@docs/ai/03-decision-log.md`
   - `@docs/ai/API_CONTRACT.md`
   - `@.agents/rules/FINPOS-ui-clean-architecture.md`
   - 4 Project-Scoped Skills (`finpos-dashboard-design`, `finpos-angular-primeng21`, `finpos-financial-dashboard-ux`, `finpos-dashboard-visual-qa`).

### B. Khảo sát mã nguồn thực tế & Khảo sát SSOT
- **SSOT Điều hướng & Phân quyền:** `src/app/layouts/dashboard_layout/models/dashboard.navigation.ts` và `src/app/core/authorization/permissions.ts`. Toàn bộ menu, route policies và quick commands được dẫn xuất trực tiếp từ đây.
- **Dịch vụ POS & Đơn hàng:** `src/app/core/services/orders/pos.service.ts`, `src/app/core/services/orders/order.service.ts`, `src/app/core/services/orders/order-receipt.service.ts`, `src/app/core/services/orders/receipt-print.service.ts`.
- **Giao diện POS Thu ngân:** `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts`, `order-create.page.html`.
- **Giao diện Chi tiết Đơn & In phiếu:** `src/app/features/dashboard/pages/orders/pages/order-detail/order-detail.page.ts`, `order-detail.page.html`, `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts`.
- **Giao diện Quản lý kho & Chuyển kho:** `src/app/features/dashboard/pages/products/pages/stock-receipt/stock-receipt.page.ts`, `src/app/features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page.ts`.
- **Giao diện Ca thu ngân & Kiểm tiền:** `src/app/features/dashboard/pages/settlements/pages/cash-shifts/cash-shifts.page.ts`, `cash-shifts.page.html`.

---

## 2. RÀ SOÁT TOÀN DIỆN 9 BƯỚC POS BASIC WORKFLOW

Rà soát chi tiết 9 bước nghiệp vụ POS theo đúng yêu cầu P0:

### Bước 1: Đăng nhập (Authentication & Session Initializing)
- **Angular Route:** `/login` hoặc Keycloak BFF redirect `/oauth2/authorization/keycloak`.
- **Dịch vụ:** `AuthService.verifySession()`, `AuthInterceptor`.
- **Typed DTO:** `OnboardingVerifyResponse` (`workspaces`, `merchantData`, `hasMerchant`).
- **Authorization:** Tải thông tin phiên làm việc từ `/api/v1/merchants/onboarding`. Nếu `hasMerchant=false`, chuyển về trạng thái `UNAUTHENTICATED`.
- **Session Expiry:** `AuthInterceptor` bắt mã lỗi HTTP 401; nếu header chứa `X-Auth-Login-Url`, điều hướng trình duyệt về trang đăng nhập của backend/BFF an toàn. Xử lý an toàn body rỗng không gây lỗi parse JSON.
- **Tính xác thực:** Không giả lập token trong localStorage; không tự tạo trạng thái đăng nhập giả.

### Bước 2: Chọn Merchant / Store (Tenant & Store Context)
- **Angular Navigation:** Dropdown chọn cửa hàng trên `DashboardNavComponent` (`app-dashboard-nav`).
- **Dịch vụ:** `StoreContextService`, `WorkspaceRequestContext`, `AuthorizationFacade`.
- **Cơ chế chuyển Store (Store Switching):**
  - Khi người dùng đổi Store trên Navbar, `StoreContextService.setCurrentStore(storeId)` phát tín hiệu reactive Signal.
  - `AuthorizationFacade` tự động gọi `ensureLoaded()` lấy lại ngữ cảnh phân quyền theo Store mới (`/api/v1/authorization/context?storeId={id}`).
  - Toàn bộ cache cục bộ của POS, modal in phiếu, modal đơn tạm giữ (Parked Orders) lập tức được làm mới và đóng lại để tránh nhầm lẫn giữa 2 chi nhánh.
- **Tính xác thực:** Không cho phép chọn Store không nằm trong danh sách được cấp quyền của membership.

### Bước 3: Tải sản phẩm và giá (Catalog & Store Pricing Loading)
- **Angular Route:** `/dashboard/orders/create` (Tab Catalog).
- **API Endpoint:** `GET /api/v1/product-management/products?view=STORE&storeId={storeId}&sellableOnly=true&page=0&size=20&sort=name,asc`.
- **Typed DTO:** `StoreProductManagementItem` (`productId`, `name`, `sku`, `effectiveDisplayPrice`, `isSellable`, `isAvailableAtStore`, `currencyCode`).
- **Loading & Error/Empty States:**
  - Đang tải: Hiển thị 8 thẻ skeleton (`p-skeleton`).
  - Lỗi mạng / Lỗi quyền: Hiển thị thông báo thân thiện kèm nút "Thử lại". Nếu giá không hợp lệ báo: "Một số sản phẩm chưa sẵn sàng bán tại cửa hàng đã chọn. Vui lòng đối chiếu với quản lý".
  - Danh mục rỗng: Hiển thị empty prompt có icon rõ ràng.
- **Bảo toàn số thực & Tiền tệ:** `effectiveDisplayPrice` bắt buộc là số nguyên minor unit an toàn (`Number.isSafeInteger`).

### Bước 4: Tạo Order CASH (CASH Order Creation & Double-submit Protection)
- **Angular Action:** Thu ngân chọn sản phẩm vào giỏ hàng -> Bấm nút "Thanh toán".
- **API Endpoint:** `POST /api/v1/orders`.
- **Headers & Idempotency:** Gửi header `Idempotency-Key` với UUID v4 duy nhất được khởi tạo và lưu trữ bền vững trong `sessionStorage` trước khi phát request HTTP.
- **Request Payload:** `storeId`, `paymentMethod: 'CASH'`, `items: [{variantId, quantity}]`. Tuyệt đối không gửi giá tiền (`unitPrice`), tổng tiền (`totalAmount`) hay thuế giả định lên server (server tự tính toán từ giá đã lưu).
- **Bảo vệ Submit lặp (Double-submit Guard):**
  - Signal `submitting` lập tức chuyển thành `true`, vô hiệu hóa nút bấm và hiển thị spinner.
  - Nếu mất kết nối hoặc timeout, `PosService` giữ nguyên khóa `idempotencyKey` và payload ban đầu; lần thử lại tiếp theo gửi đúng khóa này để backend hoàn trả Order đã tạo thay vì sinh đơn thứ hai.
- **Phản hồi:** Order DTO có trạng thái `AWAITING_PAYMENT`, tổng tiền chính xác từ backend (ví dụ: 2 sp x 16.000 = 32.000 VND).

### Bước 5: Xác nhận tiền mặt cho Own-Order (Cashier Own-Order Confirmation)
- **Angular Action:** Thu ngân kiểm tra tiền mặt từ khách -> Bấm nút "Xác nhận đã thu tiền mặt".
- **Quyền hạn (Authorization):**
  - Quản lý có `ORDER_PAYMENT_CONFIRM`: được phép xác nhận mọi đơn tại chi nhánh (`ALLOWED_STORE_WIDE`).
  - Thu ngân có `ORDER_PAYMENT_CONFIRM_OWN`: chỉ được phép xác nhận đơn do chính mình tạo (`cashierKeycloakUserId === currentUserId`) và phương thức là `CASH` (`ALLOWED_OWN_ORDER`).
  - Đơn của đồng nghiệp: nút bị vô hiệu hóa kèm lý do "Đơn hàng được tạo bởi nhân viên khác. Bạn không thể xác nhận đơn của người khác" (`DENIED_OTHER_STAFF`).
  - Thu ngân chưa có capability: nút bị vô hiệu hóa kèm lý do "Chưa được cấp quyền ORDER_PAYMENT_CONFIRM_OWN. Đang chờ Quản lý duyệt" (`DENIED_NO_OWN_CAPABILITY`).
- **API Endpoint:** `POST /api/v1/orders/{orderId}/confirm-direct-payment` với body `{"paymentMethod": "CASH"}`.
- **Xử lý Timeout / Mạng chập chờn (P0 Safety):**
  - Nếu request confirm bị timeout hoặc lỗi mạng 500/504, frontend đặt kết quả là `UNKNOWN`.
  - Tuyệt đối không tự động gửi lại request thanh toán (tránh double charge hoặc ghi nhận sai).
  - Hiển thị thông báo hướng dẫn: "Yêu cầu bị Timeout hoặc máy chủ bận. Trạng thái kết quả chưa xác định (UNKNOWN). Không tự động thử lại thanh toán. Vui lòng nhấn 'Kiểm tra trạng thái' trước khi thao tác tiếp".

### Bước 6: Kiểm tra trạng thái Authoritative (Authoritative Own Payment Status)
- **Angular Action:** Bấm nút "Kiểm tra trạng thái".
- **Dual-path Routing:**
  - Nếu Actor có `ORDER_READ`: gọi `OrderService.getOrder(orderId)`.
  - Nếu Actor là Thu ngân chỉ có `ORDER_PAYMENT_CONFIRM_OWN`: gọi `OrderService.getOwnPaymentStatus(orderId)`.
- **API Endpoint:** `GET /api/v1/orders/{orderId}/own-payment-status`.
- **Typed DTO:** `OwnOrderPaymentStatusResponse` (`orderId`, `storeId`, `cashierKeycloakUserId`, `orderStatus`, `paymentMethod`, `totalAmount`, `currencyCode`, `evidenceSource`, `observedAt`). Phản hồi trả trực tiếp DTO, không có bọc `data`.
- **Xử lý kết quả & Tránh suy diễn:**
  - Phân biệt rõ `orderStatus` (trạng thái vòng đời đơn: PAID, AWAITING_PAYMENT, COMPLETED, CANCELLED) với trường `status` cũ.
  - Bảo toàn chuỗi `totalAmountString` từ trường `totalAmount: "32000.00"` của server, không ép qua float JS để tránh sai số.
  - Nếu `currencyCode === null`, không tự động gán 'VND', hiển thị kèm chú thích `(chưa lưu đơn vị)`.
  - Header `Cache-Control: no-store` đảm bảo luôn đọc dữ liệu persisted mới nhất từ PostgreSQL.

### Bước 7: Xem phiếu bán hàng (Receipt Snapshot Inspection)
- **Angular Action:** Bấm nút "In phiếu bán hàng" (sau khi đơn đã PAID).
- **Dual-path Routing:**
  - Quản lý có `ORDER_READ`: gọi `GET /api/v1/orders/{id}/receipt` (cho phép PAID, FULFILLED, COMPLETED).
  - Thu ngân có `ORDER_PAYMENT_CONFIRM_OWN`: gọi `GET /api/v1/orders/{id}/own-receipt` (chỉ cho phép PAID + CASH).
- **API Endpoint:** `GET /api/v1/orders/{id}/own-receipt`.
- **Ranh giới trạng thái (Receipt Lifecycle Compatibility):**
  - Với đơn `FULFILLED` hoặc `COMPLETED`, giao diện thu ngân hiển thị huy hiệu thông tin: "In phiếu: Chờ duyệt mở rộng (status)". Không cho phép gọi API để tránh phát sinh lỗi 409 `OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER` gây hiểu nhầm cho người dùng.
- **Xử lý lỗi chi tiết:**
  - 401: Báo hết hạn phiên làm việc.
  - 403: Báo từ chối truy cập (không lộ dữ liệu đơn khác).
  - 404: Báo tính năng in phiếu riêng chưa triển khai trên backend đang chạy (thay vì báo "không tìm thấy đơn").
  - 409: Báo đơn chưa đủ điều kiện in phiếu (yêu cầu PAID và CASH).

### Bước 8: In phiếu 58mm / 80mm (Paper Size Selection & Isolated Printing)
- **Giao diện Modal In:** Lựa chọn khổ giấy 58 mm hoặc 80 mm qua dropdown.
- **Dịch vụ In độc lập:** `ReceiptPrintService.print(content, width)`.
- **Cơ chế in an toàn:**
  - Không gọi lệnh `window.print()` trực tiếp trên cửa sổ ứng dụng (tránh in lẫn sidebar, navbar hoặc thanh cuộn).
  - Khởi tạo một thẻ `<iframe>` ẩn trong DOM, nạp style `@page { size: ${width}mm auto; margin: 2mm; }`, sao chép cấu trúc snapshot HTML đã render của phiếu vào iframe và kích hoạt lệnh in.
  - Tự động hủy iframe sau khi đóng hộp thoại in (`afterprint`).
  - Giao diện thông báo rõ ràng: "Đã yêu cầu mở hộp thoại in. Hệ thống không xác nhận giấy đã được in" (không coi preview là physical printer PASS).

### Bước 9: Tạo giao dịch mới / Đơn mới (New Sale & State Isolation)
- **Angular Action:** Bấm nút "Giao dịch mới" (hoặc "Đơn mới").
- **Cơ chế xử lý:**
  - Nếu đơn hàng hiện tại đang ở trạng thái `AWAITING_PAYMENT`, hệ thống tự động lưu tạm đơn vào danh sách chờ (Parked Orders) theo đúng định danh thu ngân và cửa hàng hiện tại (`posadvance_parked_orders_{merchantId}_{storeId}_{userId}`) trước khi giải phóng quầy POS.
  - Nếu đơn hàng đã hoàn tất (`PAID`, `FULFILLED`, `COMPLETED`, `CANCELLED`), hệ thống gọi `pos.finish()`, xóa khóa lưu trữ `posadvance_checkout_attempt:{identity}` khỏi `sessionStorage`.
  - Giỏ hàng được xóa rỗng (`cartItems = []`), lỗi thao tác được dọn dẹp (`actionError = null`), catalog được làm mới.
- **Tính an toàn tuyệt đối:** Thao tác New Sale là thao tác dọn dẹp cục bộ trên trình duyệt, tuyệt đối không gửi request tạo đơn rác hoặc phát sinh thanh toán mới lên máy chủ.

---

## 3. CÁC CẢI TIẾN & SỬA LỖI BASIC UI TRONG WAVE 1.2

Trong quá trình rà soát độc lập, phát hiện và sửa các điểm giao diện có thể gây ảnh hưởng demo:

### 1. Sửa lỗi cấu trúc hiển thị CashShift khi tính năng bị tắt (CashShift OFF presentation)
- **Vấn đề phát hiện:** Trong `cash-shifts.page.html`, nhánh `@if(!c.enabled)` bị đóng thẻ sớm, khiến câu lệnh `@else` phía sau bị gán nhầm vào `@if(auth.isOwner()...)`. Khi thu ngân hoặc người dùng không phải Owner mở trang, giao diện nhảy vào nhánh `@else` và hiển thị toàn bộ bảng ca làm việc và form mở ca, mặc dù tính năng đang ở trạng thái `c.enabled = false`.
- **Khắc phục:** Tái cấu trúc lại khối điều kiện Angular:
  - Khi `!c.enabled`: Hiển thị khung cảnh báo màu vàng chuẩn: `Chưa khả dụng: {{c.boundaryStatus}}. Cần migration sandbox và timezone Store được xác minh; không có nút bật giả`. Chỉ hiển thị form nhập timezone IANA nếu là Owner có quyền `STORE_UPDATE`.
  - Nhánh `@else` (khi `c.enabled = true`): Mới hiển thị form mở ca, bảng ca làm việc, bảng giao dịch và lịch sử đối soát.
- **Kiểm chứng:** Bổ sung unit test khẳng định khi `c.enabled = false`, không xuất hiện nút "Mở ca" và không hiển thị bảng `p-table` ca làm việc trong DOM.

### 2. Nâng cấp bộ kiểm định Snapshot phiếu bán hàng (Robust Snapshot Validator)
- **Vấn đề:** Trong `order-receipt.service.ts`, hàm `validateReceiptSnapshot` ban đầu ép kiểu trực tiếp `val = value as OrderReceipt`. Nếu backend candidate trả về raw DTO trực tiếp hoặc trong tương lai có API Gateway bọc `{ data: ... }`, quá trình xác minh có thể bị lỗi.
- **Khắc phục:** Thêm bước kiểm tra an toàn:
  ```typescript
  const raw = value as any;
  const val = (raw && typeof raw === 'object' && 'data' in raw && raw.data) ? (raw.data as OrderReceipt) : (raw as OrderReceipt);
  ```
- **Kiểm chứng:** Bổ sung unit test trong `order-receipt.service.spec.ts` kiểm tra cả 2 trường hợp: nhận raw DTO trực tiếp và nhận đối tượng bọc `data`. Cả 2 đều pass 100%.

### 3. Đồng bộ ngữ cảnh trạng thái trong Chi tiết đơn hàng
- **Khắc phục:** Trong `order-detail.page.html`, cập nhật thẻ `<app-order-receipt>` truyền đầy đủ các thuộc tính ngữ cảnh `[orderStatus]="current.status"` và `[paymentMethod]="current.paymentMethod"` đồng bộ với trang POS tạo đơn.

---

## 4. BẢNG ĐỐI CHIẾU HỢP ĐỒNG BACKEND MAIN (CODEX 31 FILES)

| Tiêu chí đối chiếu | Đặc tả Backend Candidate (Codex 31 files) | Triển khai Frontend Angular (PosAdvance) | Trạng thái đồng bộ |
|---|---|---|---|
| **Route tra cứu thanh toán riêng** | `GET /api/v1/orders/{orderId}/own-payment-status` | `OrderService.getOwnPaymentStatus(orderId)` | **KHỚP 100%** |
| **Route in phiếu bán hàng riêng** | `GET /api/v1/orders/{orderId}/own-receipt` | `OrderReceiptService.getOwnReceipt(orderId)` | **KHỚP 100%** |
| **Cấu trúc DTO phản hồi OWN** | Raw DTO trực tiếp, không có `ApiResponse` / `data` wrapper | Trực tiếp xử lý DTO, hỗ trợ unwrap fallback | **KHỚP 100%** |
| **Phân biệt trạng thái đơn hàng** | Trả về `orderStatus` (enum OrderStatus) | Frontend map `orderStatus` vào `status` hiển thị, không nhầm lẫn với Finance | **KHỚP 100%** |
| **Bảo toàn số thập phân tiền tệ** | `totalAmount` là `BigDecimal.toPlainString` (chuỗi) | Giữ nguyên thuộc tính `totalAmountString` dạng chuỗi, không ép float | **KHỚP 100%** |
| **Xử lý đơn vị tiền tệ null** | `currencyCode` có thể trả về `null` | Không tự suy diễn thành VND, hiển thị chú thích `(chưa lưu đơn vị)` | **KHỚP 100%** |
| **Phân quyền xác nhận tiền mặt** | `ORDER_PAYMENT_CONFIRM_OWN` cho chính creator tại Store | `AuthorizationFacade.can(PERMISSIONS.ORDER.CONFIRM_OWN)` + đối chiếu creator ID | **KHỚP 100%** |
| **Phân quyền chuyển kho chi tiết** | `TRANSFER_CREATE`, `TRANSFER_DISPATCH`, `TRANSFER_RECEIVE`, `TRANSFER_CANCEL_DRAFT`, `TRANSFER_CANCEL_IN_TRANSIT` | Kiểm tra granular theo từng Store nguồn/đích qua `canAtStore()` | **KHỚP 100%** |
| **Chính sách in phiếu riêng** | Giới hạn strictly cho đơn `PAID` và phương thức `CASH` | Chặn in trước khi PAID; đơn FULFILLED/COMPLETED hiển thị huy hiệu chờ duyệt | **KHỚP 100%** |

---

## 5. KẾT QUẢ KIỂM THỬ KỸ THUẬT & BUILD

### A. Kiểm thử đơn vị (Unit Tests)
- **Lệnh thực thi:** `npm test -- --watch=false`
- **Kết quả:**
  - **40/40 test files passed (100%)**
  - **258/258 unit tests passed (100%)**
  - 0 failed, 0 errors, 0 skipped.
  - Thời gian thực thi: ~14.4 giây.

### B. Biên dịch sản phẩm (Production Build)
- **Lệnh thực thi:** `npm run build`
- **Kết quả:**
  - **Exit Code: 0 (Thành công hoàn toàn)**
  - Thư mục đầu ra: `dist/fintech-dashboard`
  - Bundle kích thước: `main-AX6IUHHB.js` (363.83 kB transfer size), CSS và lazy chunks được tối ưu đầy đủ.

### C. Kiểm tra quy tắc Em-dash (Zero Em-dash Check)
- **Lệnh kiểm tra:** Quét toàn bộ file sửa đổi và báo cáo tìm ký tự `\u2014`.
- **Kết quả:** **0 vi phạm**.

---

## 6. DANH SÁCH CHỨC NĂNG SẴN SÀNG VS CHƯA KIỂM THỬ RUNTIME

### A. Các chức năng Basic đã sẵn sàng 100% về Code & Unit Test
1. **POS Thu ngân (Cashier Checkout Flow):** Tạo đơn hàng CASH, gửi Idempotency-Key, bảo vệ submit lặp, lưu tạm đơn chờ (Parked Orders), khôi phục đơn tạm giữ.
2. **Quyền xác nhận tiền mặt Thu ngân (Own-Order Confirmation):** Phân định rạch ròi giữa quản lý (`ORDER_PAYMENT_CONFIRM`) và thu ngân (`ORDER_PAYMENT_CONFIRM_OWN`), đối chiếu `cashierKeycloakUserId`.
3. **Tra cứu trạng thái riêng (`/own-payment-status`):** Đọc persisted order snapshot, hiển thị trung thực trạng thái backend mà không cần quyền `ORDER_READ`.
4. **In phiếu bán hàng 58mm/80mm (`/own-receipt`):** Xem trước snapshot giá, in qua iframe độc lập, kiểm soát chặt chẽ trạng thái PAID+CASH.
5. **Lịch sử đơn hàng (`/dashboard/orders/list`):** Bảng PrimeNG `<p-table>`, lazy loading, skeleton, tìm kiếm mã đơn, lọc trạng thái.
6. **Chi tiết đơn hàng (`/dashboard/orders/detail/:id`):** Kiểm soát Store scope, xác nhận thanh toán hoặc hủy đơn đúng quyền, tích hợp xem phiếu bán hàng.
7. **Quản lý chuyển kho (`/dashboard/products/inventory/transfer`):** Phân quyền chi tiết 5 hành động chuyển kho độc lập theo Store nguồn và Store đích.
8. **Nhập kho ban đầu (`/dashboard/products/inventory/receipt`):** Xem danh sách phiếu nhập kho, modal tạo phiếu nhập, chi tiết phiếu.
9. **Cấu hình PayOS (`/dashboard/settlements/payos-config`):** Quản lý API Key, xử lý 403 Forbidden khi thiếu quyền `FINANCE_BANK_VIEW`, không hiển thị trạng thái kết nối giả.
10. **Trình bày Ca thu ngân khi tắt (CashShift OFF presentation):** Hiển thị banner cảnh báo tính năng chưa khả dụng, không rò rỉ bảng ca khi chưa bật flag.

### B. Các chức năng chưa kiểm thử Runtime (17 Cases Gated)
- Toàn bộ 17 kịch bản trong `WAVE_1_2_POS_UAT_CHECKLIST.md` (S01-S08, N01-N09) hiện ở trạng thái **`NOT_RUN`**.
- Lý do: Theo quy định an toàn của dự án và Owner, chưa có môi trường disposable database PostgreSQL rỗng được phê duyệt; không tự ý gọi endpoint ghi dữ liệu lên môi trường chưa được xác nhận.

---

## 7. DANH SÁCH BLOCKER & HƯỚNG TIẾP THEO

### A. Danh sách Blockers hiện tại
1. **Phê duyệt môi trường Disposable (Gated QA-D04):** Cần Owner phê duyệt thông số host/port/database disposable rỗng để tiến hành chạy runtime smoke test.
2. **Áp dụng 31 file backend vào main (Gated Codex):** Codex đang chờ Owner phê duyệt thứ tự áp dụng 31 file candidate vào nhánh main. Khi Codex hoàn tất, frontend sẽ đối chiếu và chạy test chung.
3. **Mở rộng in phiếu cho đơn FULFILLED/COMPLETED:** Đang chờ Owner xem xét đề xuất mở rộng endpoint `/own-receipt` của backend cho phép thu ngân in lại phiếu đối với đơn tiền mặt ở trạng thái FULFILLED và COMPLETED.

### B. Kế hoạch tiếp theo
1. Khi Codex bàn giao `WAVE_1_2_MAIN_INTEGRATION_REPORT.md`:
   - Xác nhận 31 file đã vào main an toàn.
   - Kiểm tra compatibility giữa Angular build và backend main build.
2. Khi Owner phê duyệt môi trường Disposable:
   - Sử dụng `WAVE_1_2_POS_UAT_CHECKLIST.md` làm bộ kịch bản nghiệm thu chính thức.
   - Thực thi từng bước từ S01 đến S08 (Happy Path) và N01 đến N09 (Negative Cases).
   - Ghi nhận log HTTP, trạng thái UI và đối soát dữ liệu database PostgreSQL để chuyển trạng thái từ `NOT_RUN` sang `PASS`.
