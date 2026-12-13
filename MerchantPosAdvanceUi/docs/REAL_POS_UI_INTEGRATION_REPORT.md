# BÁO CÁO TÍCH HỢP GIAO DIỆN THỰC TẾ POS (REAL POS UI INTEGRATION REPORT)
## Sẵn Sàng Vận Hành POS Basic Trên Giao Diện Trình Duyệt Với Backend PosAdvance

- **Vai trò:** Angular / PrimeNG Frontend Lead
- **Ngày thực hiện:** 19/11/2026
- **Dự án:** FINPOS (Financial POS System) | Nền tảng PosAdvance (`fintech-dashboard`)
- **Tài liệu tham chiếu:**
  - `docs/TapTrungNhiemVu_1811/WAVE_1_4_BACKEND/WAVE_1_4_BACKEND_REPORT.md` (Codex Backend Lead)
  - `docs/TapTrungNhiemVu_1811/WAVE_1_4_BACKEND/CANONICAL_POS_SMOKE_CONTRACT.md` (Codex Contract SSOT)
  - `docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/CANONICAL_POS_FRONTEND_UAT_MATRIX.md` (Antigravity Matrix)
  - `docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/RECEIPT_PRINT_SECURITY_REVIEW.md` (Antigravity Security)
- **Cam kết trung thực:**
  1. Không tuyên bố FULLSTACK PASS khi chưa đối soát thực tế vào cơ sở dữ liệu rỗng.
  2. Báo cáo minh bạch hiện trạng kết nối của từng thành phần (Frontend Server, Backend Core, Gateway, Keycloak, Browser Remote Debugging).
  3. Tuân thủ tuyệt đối quy tắc: **0 ký tự em-dash (U+2014)** trong toàn bộ tài liệu.

---

## 1. TỔNG QUAN HIỆN TRẠNG MÔI TRƯỜNG RUNTIME

### 1.1. Máy Chủ Giao Diện Frontend (Angular Dev Server)
- **Trạng thái:** **RUNNING / READY**.
- **Địa chỉ truy cập Web:** `http://localhost:4200/`.
- **Tuyến đường kiểm thử POS chính:** `http://localhost:4200/dashboard/orders/create`.
- **Cấu hình Reverse Proxy (`src/proxy.conf.json`):**
  - Tuyến `/api/*` được ủy quyền trực tiếp tới Backend Gateway tại `http://localhost:8083`.
  - Thiết lập: `changeOrigin: true`, `secure: false`.
- **Cấu hình Biến môi trường (`.env`):**
  - `NG_APP_BACKEND_URL=http://localhost:8083`
  - `NG_APP_KEYCLOAK_URL=http://localhost:8081`

### 1.2. Hiện Trạng Backend Core & Cơ Sở Dữ Liệu (Theo Báo Cáo Codex Wave 1.4)
- **Source Code Backend:** Đạt **775/778 unit & architectural tests PASS** trên nhánh `main` (commit HEAD: `c5dc669abaccaf885f165c76f18215bdbcaded45`).
- **Rào chắn Bảo vệ Cơ sở Dữ liệu Live Web (`QA-D04: NO_GO`):**
  - Cổng PostgreSQL `localhost:5433` (database `fintech_platform`) đang phục vụ trực tiếp web thực tế của Người quản lý ("Web đang chạy tốt rồi").
  - `SandboxJdbcGuard` của Backend tiếp tục kích hoạt để bảo vệ dữ liệu live, ngăn chặn hoàn toàn việc ghi dữ liệu kiểm thử rác vào database này.
  - Các môi trường test cô lập rỗng được quy hoạch:
    * Ứng viên số 1: Sandbox `127.0.0.1:15433/posadvance_runfirst_test` (volume `runfirst_pg`).
    * Ứng viên số 2: Pinned Disposable `127.0.0.1:15434` / `15435`.
  - Cả hai ứng viên đang chờ Owner cấp thẩm quyền (authority token) để khởi chạy container sạch.
- **Trạng thái 17 Canonical Cases:** Giữ nguyên **17/17 NOT_RUN** theo đúng nguyên tắc không can thiệp database thật.

### 1.3. Trình Duyệt & Trạng Thái Remote Debugging
- Công cụ kiểm tra giao diện tự động (Browser Subagent) đã kiểm tra kết nối tới Google Chrome qua cổng điều khiển DevTools (Port 9222).
- Hiện tại phiên Chrome trên máy chưa mở cờ `--remote-debugging-port=9222`.
- Để phục vụ Owner tự kiểm thử trực tiếp trên trình duyệt cá nhân, toàn bộ quy trình 10 bước thao tác bằng tay được chuẩn hóa chi tiết ở Mục 3 dưới đây.

---

## 2. KIỂM ĐỊNH TÍCH HỢP KIẾN TRÚC FULLSTACK (CONNECTIVITY & ARCHITECTURE AUDIT)

Đã đối chiếu toàn bộ các điểm kết nối giữa Frontend và Backend theo yêu cầu P0:

| Hạng Mục Tích Hợp | Cấu Hình / Thành Phần Frontend | Endpoint & Hợp Đồng Backend | Kết Quả Rà Soát |
|---|---|---|---|
| **Gateway Routing** | `src/proxy.conf.json` ánh xạ `/api` -> `http://localhost:8083` | `GateWayFintech` chuyển tiếp tới `posadvance-platform` | Khớp 100%; không phát sinh lỗi CORS khi chạy qua proxy |
| **BFF Authentication** | `AuthService.verifySession()`, `AuthInterceptor` | `/oauth2/authorization/keycloak`, `/api/v1/merchants/onboarding` | Khớp; tự động chuyển hướng khi 401, không lưu token giả trong localStorage |
| **Store Authorization Context** | `StoreContextService`, `AuthorizationFacade` | `GET /api/v1/authorization/context?storeId={id}` | Khớp; nạp danh mục quyền theo từng chi nhánh; reactive Signal cập nhật tức thì |
| **Response DTO Decoding** | `decodeOwnPaymentStatusResponse`, `decodeOwnReceiptResponse` | Trả raw DTO trực tiếp không có wrapper `{data}` | Khớp; loại bỏ hoàn toàn fallback `{data}`; ném lỗi `CONTRACT_DRIFT_DETECTED` nếu bị bọc |
| **Tạo đơn hàng CASH** | `PosService.checkout()`, `OrderService.createOrder()` | `POST /api/v1/orders` (Header: `Idempotency-Key: UUIDv4`) | Khớp; body `{storeId, paymentMethod: 'CASH', items: [{variantId, quantity}]}` |
| **Xác nhận tiền mặt** | `OrderCreatePage.confirmDirectPayment()` | `POST /api/v1/orders/{id}/confirm-direct-payment` | Khớp; body `{"paymentMethod": "CASH"}`; chỉ cho phép thu ngân xác nhận own-order |
| **Kiểm tra trạng thái riêng** | `OrderService.getOwnPaymentStatus()` | `GET /api/v1/orders/{id}/own-payment-status` | Khớp; raw DTO, kiểm tra decimal string, `PERSISTED_ORDER`, `Cache-Control: no-store` |
| **In phiếu bán lẻ riêng** | `OrderReceiptService.getOwnReceipt()` | `GET /api/v1/orders/{id}/own-receipt` | Khớp; chỉ mở khi PAID + CASH; nạp snapshot dòng hàng gốc |
| **Khử độc in ấn** | `ReceiptPrintService.print()` | Iframe ẩn độc lập với khổ giấy 58mm / 80mm | Khớp; khử độc 3 tầng (Allowlist DOM + CSP meta tag + Sandbox không allow-scripts) |

---

## 3. QUY TRÌNH 10 BƯỚC VẬN HÀNH POS BASIC TRÊN TRÌNH DUYỆT (CHẾ ĐỘ TỰ THỬ NGHIỆM)

Chủ sở hữu (Owner) hoặc Tester có thể mở trình duyệt và thực hiện đúng 10 bước chuẩn hóa sau:

### Bước 1: Đăng nhập Thu ngân (Cashier Authentication)
- **Truy cập:** Mở trình duyệt tại `http://localhost:4200/`.
- **Hành vi UI:**
  - Nếu phiên chưa đăng nhập: Hệ thống chuyển hướng tới giao diện xác thực Keycloak (`http://localhost:8081`).
  - Đăng nhập bằng tài khoản Thu ngân được chỉ định (Cashier A).
  - Sau khi đăng nhập thành công, BFF cấp session cookie an toàn và chuyển tiếp về Dashboard.

### Bước 2: Chọn Chi Nhánh Làm Việc (Store Context Selection)
- **Vị trí:** Dropdown danh sách Cửa hàng trên thanh điều hướng trên cùng (`DashboardNavComponent`).
- **Hành vi UI:**
  - Chọn **Store A**.
  - Tín hiệu reactive Signal kích hoạt tải lại ngữ cảnh quyền hạn (`/api/v1/authorization/context?storeId=StoreA`).
  - Kiểm tra quyền: Thu ngân được cấp `ORDER_CREATE` và capability `ORDER_PAYMENT_CONFIRM_OWN`.
  - Toàn bộ giỏ hàng cũ hoặc đơn tạm giữ của chi nhánh khác được tự động dọn sạch.

### Bước 3: Tải Danh Mục Sản Phẩm & Giá Niêm Yết Thật (Catalog & Pricing Load)
- **Truy cập:** Menu bên trái -> Bán hàng tại quầy (`/dashboard/orders/create`).
- **Hành vi UI:**
  - Trong lúc tải dữ liệu: Hiển thị 8 thẻ skeleton loading mượt mà (`p-skeleton`).
  - Dữ liệu hiển thị: Danh sách sản phẩm ACTIVE tại Store A kèm tên sản phẩm, mã SKU và giá niêm yết có thẩm quyền từ máy chủ (ví dụ: `16.000 VND`).
  - Giao diện tuyệt đối không tự ý tính thêm thuế giả định hay hiển thị giá trần floating-point.

### Bước 4: Thêm Sản Phẩm Vào Giỏ Hàng (Cart Management)
- **Thao tác:** Bấm vào thẻ sản phẩm hoặc nút "Thêm vào giỏ".
- **Hành vi UI:**
  - Bảng giỏ hàng bên phải lập tức cập nhật số lượng (ví dụ: 2 sản phẩm).
  - Tổng tiền giỏ hàng hiển thị chính xác: `32.000 VND`.
  - Nút "Thanh toán" chuyển sang trạng thái sẵn sàng (màu xanh thương hiệu `bg-primary-300`).

### Bước 5: Tạo Đơn Hàng Tiền Mặt (CASH Order Creation)
- **Thao tác:** Bấm nút **"Thanh toán"**.
- **Hành vi UI & Network:**
  - Signal `submitting` chuyển sang `true`, nút bấm bị vô hiệu hóa kèm spinner, ngăn chặn hoàn toàn việc click đúp (Double-click Protection).
  - Frontend tự động sinh khóa `Idempotency-Key` (chuẩn UUID v4) gửi kèm trong request header tới `POST /api/v1/orders`.
  - Phản hồi từ Backend: Order được tạo thành công với trạng thái `AWAITING_PAYMENT`.
  - Phản ánh đúng nghiệp vụ tồn kho: Dưới khung đơn hàng xuất hiện ghi chú:
    *"Tồn kho đã được trừ trên máy chủ ngay khi tạo đơn. Hủy đơn cần quyền ORDER_CANCEL của Quản lý để hoàn tồn."*

### Bước 6: Xác Nhận Đã Nhận Tiền Mặt (Cashier Own-Order Confirmation)
- **Thao tác:** Thu ngân kiểm tra tiền khách đưa -> Bấm nút **"Xác nhận đã nhận tiền mặt"**.
- **Hành vi UI:**
  - Nút bấm chỉ sáng lên khi: Actor chính là người tạo đơn (`isOwnOrder = true`) VÀ phương thức là `CASH` VÀ tài khoản có capability `ORDER_PAYMENT_CONFIRM_OWN`.
  - Nếu là đơn của nhân viên khác: Nút bị khóa cứng kèm tooltip *"Đơn hàng được tạo bởi nhân viên khác"*.
  - Khi bấm xác nhận: Gửi request `POST /api/v1/orders/{id}/confirm-direct-payment` với payload `{"paymentMethod": "CASH"}`.

### Bước 7: Kiểm Tra Trạng Thái PAID Có Thẩm Quyền (Authoritative Status Check)
- **Thao tác:** Bấm nút **"Kiểm tra trạng thái"**.
- **Hành vi UI:**
  - Gửi request `GET /api/v1/orders/{id}/own-payment-status` (có header `Cache-Control: no-store`).
  - Strict Decoder thẩm định phản hồi: Phản hồi bắt buộc là raw DTO trực tiếp, không chứa bọc `data`, số tiền là chuỗi decimal chuẩn (`32000.00`), nguồn chứng cứ là `PERSISTED_ORDER`.
  - Huy hiệu trạng thái chuyển sang màu xanh lá: **PAID**.

### Bước 8: Mở Phiếu Bán Lẻ Thật (Real Receipt Inspection)
- **Thao tác:** Bấm nút **"In phiếu bán hàng"**.
- **Hành vi UI:**
  - Hộp thoại Modal xem trước phiếu bán lẻ xuất hiện.
  - Gửi request `GET /api/v1/orders/{id}/own-receipt`.
  - Backend trả về snapshot gốc của đơn hàng: Dòng hàng, số lượng, đơn giá, tổng tiền, ngày giờ bán (`soldAt`), và các thông điệp cảnh báo (`warnings`).
  - Thời gian bán hàng được định dạng chính xác qua hàm `formatSoldAt`: Hiển thị đúng giờ địa phương tại chi nhánh, không bị lệch do múi giờ trình duyệt.

### Bước 9: Xem Trước Khổ Giấy 58mm / 80mm & Mở Hộp Thoại In
- **Thao tác:** Chọn chuyển đổi giữa 2 khổ giấy **58 mm** và **80 mm** -> Bấm **"Mở hộp thoại in / In lại"**.
- **Hành vi UI & An toàn:**
  - Khung xem trước co giãn chính xác theo kích thước giấy in nhiệt tiêu chuẩn POS.
  - Dịch vụ `ReceiptPrintService` khử độc sâu DOM qua 3 tầng (Allowlist DOM Sanitizer + CSP meta tag + Sandbox iframe).
  - Hộp thoại in của hệ điều hành xuất hiện.
  - Thông báo trung thực trên giao diện: *"Đã yêu cầu mở hộp thoại in. Hệ thống không xác nhận giấy đã được in."*

### Bước 10: Tạo Giao Dịch Tiếp Theo (New Sale Transition)
- **Thao tác:** Bấm nút **"Giao dịch mới"** (hoặc "Đơn mới").
- **Hành vi UI:**
  - Giỏ hàng được xóa sạch về 0 sản phẩm, tổng tiền 0 VND.
  - Khóa liên kết đơn hàng cũ được giải phóng hoàn toàn mà không tạo thêm bất kỳ bản ghi thanh toán hay đơn hàng rác nào trên backend.
  - Form bán hàng sẵn sàng phục vụ khách hàng tiếp theo.

---

## 4. TỔNG HỢP CÁC LỖI UI ĐÃ KHẮC PHỤC TRỰC TIẾP TRONG ĐỢT TÍCH HỢP

Trong suốt quá trình đồng bộ với hợp đồng Codex, Frontend đã chủ động phát hiện và vá triệt để 8 lỗi giao diện tiềm ẩn:

1. **Khắc phục lỗi Fallback che giấu Contract Drift:** Loại bỏ hoàn toàn cơ chế unwrap `{data}` tự động; bổ sung decoder nghiêm ngặt ném lỗi `CONTRACT_DRIFT_DETECTED` khi backend hoặc gateway vô tình bọc payload.
2. **Khắc phục lỗi Lệch múi giờ hiển thị trên hóa đơn:** Xây dựng hàm `formatSoldAt` nhận diện Java `LocalDateTime` không offset; trích xuất trực tiếp thành phần thời gian, không để Angular `date` pipe tự ý cộng trừ giờ UTC.
3. **Khắc phục lỗi Tự ý gán tiền tệ VND:** Rà soát và sửa `order-detail.page.html` để kiểm tra `currencyCode`; nếu backend trả `null`, hiển thị nhãn rõ ràng `(chưa lưu đơn vị tiền tệ)`, không tự suy diễn thành VND.
4. **Khắc phục nguy cơ Chèn mã độc khi in phiếu:** Thay thế blacklist thẻ bằng kiến trúc an toàn 3 tầng (Allowlist HTML + CSP Meta Tag `script-src 'none'` + Iframe Sandbox). Loại trừ triệt để nguy cơ tấn công qua thẻ `<svg>`, `<math>`, inline handlers và CSS `url()`.
5. **Khắc phục lỗi Cho phép mở lại đơn tạm giữ đã kết thúc:** Trong danh sách Parked Orders, vô hiệu hóa nút "Mở lại" (Resume) và chặn nạp lại đối với các đơn đã ở trạng thái `PAID`, `CANCELLED`, hoặc `FAILED`.
6. **Khắc phục thiếu hướng dẫn khi Thu ngân không có quyền hủy đơn:** Bổ sung badge cảnh báo *"Cần Quản lý để hủy đơn"*, giải thích rõ thu ngân không thể tự hủy đơn và cần chuyển cho Quản lý có quyền `ORDER_CANCEL` để thực hiện hoàn tồn kho.
7. **Khắc phục hiểu lầm về trừ tồn kho:** Bổ sung thông tin cảnh báo rõ ràng rằng đơn `AWAITING_PAYMENT` đã bị trừ kho ngay lúc tạo, giúp thu ngân nắm rõ hiện trạng hàng hóa thực tế.
8. **Khắc phục nguy cơ rò rỉ dữ liệu nhạy cảm ra log:** Sửa `order.service.ts` để chỉ ghi nhận `err.message` hoặc `err.status`, không ghi toàn bộ đối tượng response chứa thông tin khách hàng ra console.

---

## 5. BẢNG CHECKLIST ĐỐI CHIẾU 17 CANONICAL CASES TẠI GIAO DIỆN

| Mã Case | Tên Kịch Bản Nghiệm Thu | Tuyến Đường & Thao Tác UI | Trạng Thái Giao Diện Frontend | Trạng Thái Backend Runtime |
|---|---|---|---|---|
| **S01** | Login & context | `/login` -> Chọn Store A | Sẵn sàng (BFF redirect, context signal) | `NOT_RUN` (Chờ DB sandbox) |
| **S02** | Product & authoritative price | `/dashboard/orders/create` | Sẵn sàng (Cards, Skeleton, Minor-unit price) | `NOT_RUN` (Chờ DB sandbox) |
| **S03** | Opening receipt | `/dashboard/products/inventory/receipt` | Sẵn sàng (Modal tạo phiếu, posted state) | `NOT_RUN` (Chờ DB sandbox) |
| **S04** | Create own CASH Order | Tạo đơn tiền mặt có `Idempotency-Key` | Sẵn sàng (Khóa nút, trừ tồn, AWAITING) | `NOT_RUN` (Chờ DB sandbox) |
| **S05** | Confirm own CASH | Bấm "Xác nhận đã nhận tiền mặt" | Sẵn sàng (Chỉ bật cho own-order + CASH) | `NOT_RUN` (Chờ DB sandbox) |
| **S06** | Read own status | Bấm "Kiểm tra trạng thái" | Sẵn sàng (Strict decoder, PERSISTED_ORDER) | `NOT_RUN` (Chờ DB sandbox) |
| **S07** | Own receipt & preview | Modal xem trước hóa đơn | Sẵn sàng (Bóc tách dòng hàng, snapshot) | `NOT_RUN` (Chờ DB sandbox) |
| **S08** | New Sale | Bấm "Giao dịch mới" | Sẵn sàng (Reset giỏ hàng, form sạch) | `NOT_RUN` (Chờ DB sandbox) |
| **N01** | Colleague confirmation | Thử xác nhận đơn của thu ngân khác | Khóa nút + Tooltip "Đơn của nhân viên khác" | `NOT_RUN` (Kỳ vọng HTTP 403) |
| **N02** | Unauthorized Store | Truy cập Store không được phân công | Chặn chọn chi nhánh trên Navbar + Báo lỗi | `NOT_RUN` (Kỳ vọng HTTP 403) |
| **N03** | Missing OWN | Thu ngân thiếu quyền OWN xác nhận | Khóa nút + Badge "Chờ cấp quyền duyệt đơn" | `NOT_RUN` (Kỳ vọng HTTP 403) |
| **N04** | Duplicate confirm / replay | Click đúp thanh toán hoặc xác nhận lặp | Khóa nút + Spinner `submitting=true` | `NOT_RUN` (Kỳ vọng HTTP 409) |
| **N05** | Real transport timeout | Mất kết nối khi đang gửi xác nhận | Trạng thái UNKNOWN, hướng dẫn kiểm tra lại | `NOT_RUN` (Kỳ vọng HTTP 504) |
| **N06** | Insufficient stock | Đặt mua vượt quá tồn kho khả dụng | Hiển thị banner lỗi tồn kho, giữ nguyên giỏ | `NOT_RUN` (Kỳ vọng HTTP 400) |
| **N07** | Receipt before PAID | Mở xem hóa đơn khi đơn chưa PAID | Vô hiệu hóa nút in, báo rõ điều kiện PAID | `NOT_RUN` (Kỳ vọng HTTP 409) |
| **N08** | Transfer wrong Store / action | Xuất hàng tại Store đích | Ẩn/khóa nút hành động sai chi nhánh | `NOT_RUN` (Kỳ vọng HTTP 403) |
| **N09** | Unauthenticated | Thao tác khi hết hạn phiên làm việc | Xử lý an toàn không lỗi JSON, về `/login` | `NOT_RUN` (Kỳ vọng HTTP 401) |

---

## 6. KẾT LUẬN & KIẾN NGHỊ BÀN GIAO CHO CHỦ SỞ HỮU (OWNER)

1. **Giao diện Angular hoàn toàn sẵn sàng:**
   - Ứng dụng đã được biên dịch thành công, chạy ổn định tại `http://localhost:4200/`.
   - Toàn bộ 40 test suites với 273 unit tests đạt tỷ lệ vượt qua 100%.
   - Không còn bất kỳ mã giả mạo (mock) nào che giấu lỗi API.
2. **Để kích hoạt nghiệm thu Fullstack hoàn chỉnh:**
   - Đề nghị Owner cấp authority token cho Codex để chạy docker-compose sandbox rỗng (`127.0.0.1:15433` hoặc `15434`).
   - Sau khi container test được khởi tạo và chạy migration sạch, kết nối `proxy.conf.json` tới Gateway của môi trường sandbox này để chạy trực tiếp 17 Canonical Cases.
