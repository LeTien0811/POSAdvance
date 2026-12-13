# BÁO CÁO TÍCH HỢP FRONTEND WAVE 1.4
## POSADVANCE: Canonical UAT Alignment & Secure POS Frontend

- **Vai trò:** Angular / PrimeNG Frontend Lead.
- **Ngày thực hiện:** 19/11/2026.
- **Dự án:** FINPOS (Financial POS System) | Nền tảng PosAdvance (`fintech-dashboard`).
- **Tài liệu nghiệm thu đồng bộ:**
  - [CANONICAL_POS_FRONTEND_UAT_MATRIX.md](file:///C:/Users/letie/Documents/ThucTapFPT/PosAdvance/docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/CANONICAL_POS_FRONTEND_UAT_MATRIX.md)
  - [RECEIPT_PRINT_SECURITY_REVIEW.md](file:///C:/Users/letie/Documents/ThucTapFPT/PosAdvance/docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/RECEIPT_PRINT_SECURITY_REVIEW.md)
- **Trạng thái kỹ thuật tổng quan:**
  - Angular Unit Tests: **40/40 test suites passed, 273/273 tests passed** (0 fail, 0 error). Tăng thêm 5 tests bảo mật chuyên sâu so với Wave 1.3 (268 -> 273).
  - Production Build: `npm run build` **hoàn tất thành công (Exit Code 0)**, thời gian biên dịch 22.04 giây.
  - Runtime Smoke Tests (Canonical): **17/17 cases ở trạng thái NOT_RUN** (bảo lưu 100% nguyên vẹn mã và mô tả gốc từ backend `RUNTIME_SMOKE_CASES.json`).
  - Additional UI Checks: **8/8 checks (UI-01 đến UI-08)** đã vượt qua kiểm chứng mã nguồn và unit test suite.
  - Tuân thủ quy chuẩn SSOT & Em-dash: **0 ký tự em-dash (U+2014)** trong toàn bộ mã nguồn, template, test suites và tài liệu báo cáo.

---

## 1. BÁO CÁO PREFLIGHT READING & KHẢO SÁT SSOT

Thực hiện đầy đủ và nghiêm ngặt quy trình Preflight Reading bắt buộc:

### A. Tài liệu & Báo cáo đối chiếu
1. `WAVE_1_3_FRONTEND_REPORT.md`: Báo cáo Wave 1.3 của Frontend về loại bỏ fallback `{data}`, xử lý cảnh báo hủy đơn trên server và khử độc in phiếu bước đầu.
2. `WAVE_1_3_BACKEND_REPORT.md`: Báo cáo Wave 1.3 của Codex, xác nhận trừ tồn kho ngay khi CREATE, hủy đơn thiếu line items bị từ chối bằng `IllegalStateException`, và trạng thái 773/776 test PASS trên main backend.
3. `RUNTIME_SMOKE_CASES.json` & `RUNTIME_SMOKE_PLAN.md`: Bộ đặc tả 17 kịch bản kiểm thử runtime chuẩn (S01-S08, N01-N09).
4. `WAVE_1_2_POS_UAT_CHECKLIST.md`: Bảng kiểm tra nghiệm thu Wave 1.2 trước khi xảy ra sai lệch mã case.
5. `WAVE_1_0B_OWN_API_CONTRACT.md`: Hợp đồng kỹ thuật DTO cho `/own-payment-status` và `/own-receipt`.
6. Notion "Tập Trung Tiến Độ" và các quy chuẩn kiến trúc (`00-project-overview.md`, `02-dashboard-ui-specification.md`, `03-decision-log.md`, `FINPOS-ui-clean-architecture.md`, 4 Project Skills).

### B. Khảo sát mã nguồn thực tế & Phát hiện sai lệch
- **Khắc phục sai lệch mã case UAT:** Ở Wave 1.3, bảng kiểm tra frontend đã tự ý thay đổi ý nghĩa một số mã case (ví dụ gán S03 thành Product Catalog, S08 thành Print Receipt, N01 thành Double Submit, N08 thành Contract Drift). Wave 1.4 đã khôi phục lại 100% chuẩn SSOT của backend: S03 là Opening Receipt, S08 là New Sale, N01 là Colleague Confirmation, N08 là Transfer wrong Store/action.
- **Tách bạch UI Checks:** Toàn bộ các kiểm tra riêng biệt của UI (Contract Drift, DOM Sanitization, CSP, Session Context, LocalDateTime Precision...) được đưa vào danh mục riêng `UI-01` đến `UI-08`, không làm biến dạng bộ 17 Canonical Cases.

---

## 2. P0: ĐỒNG BỘ MA TRẬN UAT CANONICAL (CANONICAL UAT ALIGNMENT)

Đã hoàn thành tài liệu [CANONICAL_POS_FRONTEND_UAT_MATRIX.md](file:///C:/Users/letie/Documents/ThucTapFPT/PosAdvance/docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/CANONICAL_POS_FRONTEND_UAT_MATRIX.md) với cấu trúc phân định rõ ràng:

### 2.1 Khôi phục 17 Canonical Cases (Backend SSOT)
- **S01:** Login and context (BFF Keycloak + Onboarding + Context API)
- **S02:** Product and authoritative price (Tải danh mục và giá niêm yết 16.000 VND)
- **S03:** Opening receipt (Nhập kho ban đầu qty 5 cost 10.000 VND, movement +5)
- **S04:** Create own CASH Order (Tạo đơn tiền mặt qty 2, trừ kho 5 -> 3, movement SALE -2)
- **S05:** Confirm own CASH (Xác nhận thu tiền mặt, Order PAID, tạo payment CASH SUCCESS)
- **S06:** Read own status (Đọc trạng thái riêng qua `/own-payment-status`, raw DTO)
- **S07:** Own receipt and preview (Xem và in phiếu bán lẻ 58/80mm qua `/own-receipt`)
- **S08:** New Sale (Dọn quầy, xóa liên kết đơn cũ, sẵn sàng phục vụ lượt khách mới)
- **N01:** Colleague confirmation (Chặn xác nhận đơn của đồng nghiệp, trả HTTP 403)
- **N02:** Unauthorized Store (Chặn thao tác trên Store không được phân công, trả HTTP 403)
- **N03:** Missing OWN (Chặn thu ngân thiếu quyền OWN xác nhận tiền mặt, trả HTTP 403)
- **N04:** Duplicate confirm and create replay (Bảo vệ submit lặp qua Idempotency-Key)
- **N05:** Real transport timeout (Mất mạng khi confirm, đặt UNKNOWN, không tự động retry)
- **N06:** Insufficient stock (Đặt mua vượt tồn kho, trả HTTP 400 Insufficient Stock)
- **N07:** Receipt before PAID (Chặn in phiếu khi đơn chưa PAID + CASH, trả HTTP 409)
- **N08:** Transfer wrong Store/action (Chặn chuyển kho sai chi nhánh nguồn/đích, trả HTTP 403)
- **N09:** Unauthenticated (Hết hạn phiên, backend trả HTTP 401, điều hướng an toàn)

Toàn bộ 17 case trên được giữ nguyên trạng thái **NOT_RUN**. Frontend **tuyệt đối không tự ý đánh dấu PASS** khi chưa có môi trường disposable và database thật.

### 2.2 Danh mục 8 Additional UI Checks
- **UI-01:** Contract Drift Detection (Phát hiện và ném lỗi khi response có wrapper `{data}`)
- **UI-02:** Deep DOM Sanitization for Printing (Khử độc DOM cho bản in hóa đơn)
- **UI-03:** Content Security Policy & Sandbox (CSP meta tag và iframe sandbox)
- **UI-04:** Context & Store Switching Guard (Dọn sạch session khi đổi Store/User)
- **UI-05:** Server-side Cancellation Warning (Cảnh báo khi đơn bị hủy trên server)
- **UI-06:** Parked Order Status Guard (Chặn mở lại đơn tạm giữ đã PAID/CANCELLED/FAILED)
- **UI-07:** Date & Timezone Precision (Bảo toàn LocalDateTime không timezone)
- **UI-08:** Currency Code Nullability (Không tự ý gán VND khi currencyCode là null)

---

## 3. P0: NÂNG CẤP BẢO MẬT IN PHIẾU BÁN LẺ (RECEIPT PRINT SECURITY)

Đã hoàn thành tài liệu đánh giá chuyên sâu [RECEIPT_PRINT_SECURITY_REVIEW.md](file:///C:/Users/letie/Documents/ThucTapFPT/PosAdvance/docs/TapTrungNhiemVu_1811/WAVE_1_4_FRONTEND/RECEIPT_PRINT_SECURITY_REVIEW.md) và triển khai nâng cấp mã nguồn tại [receipt-print.service.ts](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/core/services/orders/receipt-print.service.ts):

### 3.1 Kiến trúc Phòng thủ 3 Tầng (Triple-layer Defense)
1. **Tầng 1 - Structural Allowlist Sanitizer:**
   - Thay thế hoàn toàn cơ chế Blacklist trước đây bằng Allowlist thẻ HTML nghiêm ngặt (`ALLOWED_TAGS`): chỉ cho phép các thẻ văn bản và bảng cần thiết (`SECTION`, `DIV`, `H1-H4`, `P`, `STRONG`, `SPAN`, `UL`, `LI`, `BR`, `TABLE`, `TR`, `TD`, `TH`...).
   - Tự động loại bỏ 100% các thẻ nguy hiểm: `<script>`, `<svg>`, `<math>`, `<object>`, `<embed>`, `<iframe>`, `<form>`, `<input>`, `<link>`, `<meta>`, `<base>`.
   - Quét và xóa toàn bộ thuộc tính sự kiện inline (`on*`), các thuộc tính nhúng nguồn (`src`, `srcdoc`, `action`), và URL nguy hiểm (`javascript:`, `vbscript:`, `data:`).
   - Kiểm duyệt thuộc tính inline `style`: nếu chứa `url(`, `expression(`, `javascript:`, `@import`, `-moz-binding`, toàn bộ thuộc tính `style` bị xóa bỏ.
2. **Tầng 2 - Native Content Security Policy (CSP Meta Tag):**
   - Đưa thẻ `<meta http-equiv="Content-Security-Policy">` vào `<head>` của iframe in:
     `default-src 'none'; style-src 'unsafe-inline'; script-src 'none'; object-src 'none'; base-uri 'none'; form-action 'none';`
   - Ngăn chặn trình duyệt thực thi Javascript hoặc tải bất kỳ tài nguyên mạng bên ngoài nào ngay từ cấp Browser Engine.
3. **Tầng 3 - Browser Iframe Sandbox:**
   - Thiết lập `frame.setAttribute('sandbox', 'allow-modals allow-same-origin');`.
   - `allow-modals` cho phép kích hoạt `window.print()`.
   - `allow-same-origin` cho phép trang cha nạp nội dung đã khử độc.
   - **Tuyệt đối không cấp `allow-scripts`**, bảo đảm Javascript hoàn toàn bị vô hiệu hóa trong iframe.

### 3.2 Bộ Kiểm thử Hồi quy Bảo mật (8/8 Tests Passed)
- Đã bổ sung các ca kiểm thử trong [receipt-print.service.spec.ts](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/core/services/orders/receipt-print.service.spec.ts):
  * Kiểm tra loại bỏ thẻ `<svg>` và script nhúng trong SVG.
  * Kiểm tra loại bỏ thẻ `<math>` MathML payload.
  * Kiểm tra loại bỏ `<iframe>` lồng nhau và `srcdoc`.
  * Kiểm tra khử độc thuộc tính `style` có chèn CSS `url('javascript:...')`.
  * Kiểm tra cấu hình thẻ CSP meta tag và thuộc tính iframe sandbox.

---

## 4. P0: HỢP ĐỒNG API OWN, XỬ LÝ NGÀY GIỜ & TIỀN TỆ

### 4.1 Xử lý Ngày giờ LocalDateTime Không Có Timezone
- **Vấn đề phát hiện:** Backend trả về `soldAt` dưới dạng Java `LocalDateTime` không có timezone (ví dụ: `"2026-11-18T09:00:00"`). Nếu dùng `date` pipe hoặc `new Date()` trong một số môi trường, trình duyệt có thể tự ý gán múi giờ UTC hoặc cộng/trừ giờ địa phương, làm sai lệch thời điểm bán hàng thực tế tại cửa hàng.
- **Giải pháp:** Cài đặt hàm `formatSoldAt` trong [order-receipt.component.ts](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts#L170-L188):
  - Nhận diện chuỗi `LocalDateTime` không có offset (`^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})`).
  - Trích xuất trực tiếp các thành phần ngày, tháng, năm, giờ, phút và ghép thành định dạng `DD/MM/YYYY HH:mm`.
  - Tuyệt đối không tự ý thêm 'Z', không ép về UTC, bảo lưu nguyên vẹn thời điểm giao dịch thực tế tại chi nhánh.
  - Đã có test kiểm thử độc lập trong `order-receipt.component.spec.ts`.

### 4.2 Xử lý Tiền tệ Nullable (`currencyCode`)
- Rà soát toàn bộ các component đơn hàng: [order-detail.page.html](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/features/dashboard/pages/orders/pages/order-detail/order-detail.page.html#L10) trước đây có hardcode `'VND'`.
- Đã sửa lại để kiểm tra `currencyCode`:
  - Nếu `currencyCode` có giá trị: hiển thị định dạng tiền tệ tương ứng.
  - Nếu `currencyCode` là `null` hoặc rỗng: hiển thị số tiền nguyên bản kèm nhãn `(chưa lưu đơn vị tiền tệ)`. Tuyệt đối không tự suy đoán thành VND.

### 4.3 Bảo Mật Ghi Log (Sanitized Logging)
- Trong [order.service.ts](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/core/services/orders/order.service.ts#L115), đã sửa lệnh ghi log lỗi từ `this.logger.error('Lỗi khi fetchOrders:', err)` thành chỉ ghi nhận `err?.message || err?.status || 'Unknown error'`.
- Loại bỏ nguy cơ in toàn bộ response payload chứa dữ liệu nhạy cảm của khách hàng ra log trình duyệt khi gặp sự cố mạng.

---

## 5. P1: ĐÓNG GÓI VÒNG ĐỜI ĐƠN HÀNG CHƯA THANH TOÁN & ĐƠN TẠM GIỮ (PARKED ORDERS)

Dựa trên kết quả xác minh từ mã nguồn backend của Codex (Wave 1.3), backend trừ tồn kho ngay thời điểm tạo đơn (`CASH CREATE` gọi `deduct` trong transaction). Do đó:
1. **Phản ánh đúng nghiệp vụ tồn kho:** Trong [order-create.page.html](file:///c:/Users/letie/Documents/ThucTapFPT/fintech_platform/fintech-dashboard/src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.html#L188-L194), bổ sung thông báo rõ ràng cho thu ngân:
   *"Tồn kho đã được trừ trên máy chủ ngay khi tạo đơn. Hủy đơn cần quyền ORDER_CANCEL của Quản lý để hoàn tồn."*
2. **Hướng dẫn Thu ngân khi thiếu quyền hủy đơn:**
   - Nếu tài khoản có quyền `ORDER_CANCEL`: hiển thị nút "Hủy đơn".
   - Nếu tài khoản là Thu ngân không có `ORDER_CANCEL`: hiển thị badge hướng dẫn *"Cần Quản lý để hủy đơn"*, hướng dẫn thu ngân chuyển cho Quản lý cửa hàng xử lý, không để thu ngân lúng túng hoặc tự ý thao tác sai.
3. **Chặn khôi phục đơn không hợp lệ (Parked Order Guard):**
   - Trong `order-create.page.ts` và `order-create.page.html`, vô hiệu hóa nút "Mở lại" (Resume) đối với bất kỳ đơn nào có trạng thái khác `AWAITING_PAYMENT` (ví dụ đơn đã `PAID`, `CANCELLED`, hoặc `FAILED`).
   - Nếu có can thiệp gọi hàm `resumeParkedOrder()`, hệ thống lập tức từ chối và báo lỗi: *"Không thể mở lại đơn hàng ở trạng thái [STATUS]. Chỉ có thể mở lại đơn đang chờ thanh toán (AWAITING_PAYMENT)."*
   - Đã có unit test kiểm chứng hành vi này trong `order-create.page.spec.ts`.

---

## 6. KẾT QUẢ KIỂM THỬ ĐƠN VỊ VÀ BIÊN DỊCH PRODUCTION

### 6.1 Kết quả Kiểm thử Đơn vị Toàn diện (Vitest)
Lệnh thực thi:
`ng test --watch=false`

- **Tổng số test suites:** **40 passed (40/40 suites)** - 100% đạt yêu cầu.
- **Tổng số tests:** **273 passed (273/273 tests)** - Tăng 5 tests bảo mật so với Wave 1.3 (268 tests).
- **Thời gian chạy:** 14.26 giây.
- **Lỗi & Hỏng hóc:** **0 fail, 0 error**.

### 6.2 Kết quả Biên dịch Production (Production Build)
Lệnh thực thi:
`npm run build`

- Trình biên dịch: `@angular/build:application` qua `@ngx-env/builder`.
- Thời gian biên dịch: 22.041 giây.
- Mã trạng thái thoát: **0 (Exit Code 0 - Thành công)**.
- Thư mục xuất bản: `fintech_platform/fintech-dashboard/dist/fintech-dashboard`.
- Tổng kích thước Initial bundle: 6.39 MB (Estimated transfer size: 703.35 kB nén).

### 6.3 Kết quả Kiểm tra Quy tắc Em-dash (Zero Em-dash)
- Đã quét tự động bằng script Python trên toàn bộ các file nguồn, template, test suites và tài liệu báo cáo tạo mới trong Wave 1.4.
- **Kết quả:** **0 ký tự em-dash (`\u2014`)**.

---

## 7. BẢNG TỔNG HỢP TRẠNG THÁI & BÀN GIAO CHO WAVE TIẾP THEO

| Hạng Mục | Trạng Thái Wave 1.4 | Ghi Chú & Ranh Giới Trách Nhiệm |
|---|---|---|
| **Mã nguồn Angular** | **IMPLEMENTED** | Đã hoàn tất các tính năng bảo mật in, xử lý ngày giờ, tiền tệ, và parked order UX |
| **Unit Tests (Vitest)** | **273/273 PASS** | 40/40 suites passed; có test bảo mật regression đầy đủ |
| **Production Build** | **BUILD SUCCESS** | `ng build` Exit Code 0, bundle sinh hoàn chỉnh |
| **API Contract Review** | **REVIEWED & ALIGNED** | Khớp 100% hợp đồng backend raw DTO; không wrapper `{data}`; kiểm tra strict DTO |
| **Runtime Smoke UAT** | **17/17 NOT_RUN** | Bảo lưu 100% tại `CANONICAL_POS_FRONTEND_UAT_MATRIX.md`; chờ môi trường disposable |

### Đề xuất Bước Tiếp theo:
1. Phối hợp cùng Owner và Backend Lead (Codex) để nhận thông số kết nối môi trường Disposable đã được phê duyệt.
2. Tiến hành chạy tuần tự 17 Canonical Cases (từ S01 đến S08, N01 đến N09) trên môi trường thật, ghi nhận network log và đối soát database.
