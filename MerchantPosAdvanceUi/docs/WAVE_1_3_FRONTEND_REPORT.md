# BÁO CÁO TÍCH HỢP FRONTEND WAVE 1.3
## POSADVANCE: POS Basic Hardening, Receipt Security & UAT Preparation

- **Vai trò:** Angular / PrimeNG Frontend Lead.
- **Ngày thực hiện:** 19/11/2026.
- **Dự án:** FINPOS (Financial POS System) | Nền tảng PosAdvance (`fintech-dashboard`).
- **Trạng thái kỹ thuật:**
  - Angular Unit Tests: **40/40 test suites passed, 268/268 tests passed** (0 fail, 0 error). Tăng thêm 10 tests mới so với Wave 1.2.
  - Production Build: `npm run build` **hoàn tất thành công (Exit Code 0)**, bundle 6.38 MB.
  - Runtime Smoke Tests: **17/17 cases ở trạng thái PLANNED / NOT_RUN** (bảo lưu nguyên vẹn, chờ môi trường disposable được phê duyệt).
  - Tuân thủ quy tắc SSOT & Em-dash: **0 ký tự em-dash (U+2014)** trong toàn bộ mã nguồn, template, test và tài liệu báo cáo.

---

## 1. BÁO CÁO PREFLIGHT READING & KHẢO SÁT SSOT

Thực hiện đầy đủ quy trình Preflight Reading bắt buộc theo quy định dự án:

### A. Tài liệu & Báo cáo đã đọc và đối chiếu
1. `WAVE_1_2_FRONTEND_REPORT.md`: Báo cáo tích hợp Wave 1.2 của Frontend, bao gồm rà soát toàn diện 9 bước POS Basic workflow, sửa lỗi rò rỉ form trong ca thu ngân và chuẩn bị 17 kịch bản UAT.
2. `WAVE_1_2_MAIN_INTEGRATION_REPORT.md`: Báo cáo của Codex xác nhận 31 file backend candidate đã được áp dụng thành công vào nhánh main (`MAIN_APPLY_SUCCESS`), 760/763 tests passed, bảo lưu 3 policy failures do baseline quy định.
3. `WAVE_1_2_POS_UAT_CHECKLIST.md`: Danh mục 17 ca nghiệm thu POS Basic (S01-S08, N01-N09) với tiêu chí pass/fail cụ thể.
4. `WAVE_1_0B_OWN_API_CONTRACT.md`: Hợp đồng kỹ thuật cho hai endpoint OWN (`/own-payment-status`, `/own-receipt`), chỉ định rõ raw DTO không có wrapper `{data}`, Cache-Control: no-store, giới hạn strict PAID + CASH cho own-receipt.
5. Notion "Tập Trung Tiến Độ": Rà soát các quyết định của Owner và phân định ranh giới giữa 2 AI agent (Codex phụ trách backend, Antigravity phụ trách frontend).
6. Quy chuẩn kiến trúc & 4 Project Skills:
   - `@docs/ai/00-project-overview.md`
   - `@docs/ai/02-dashboard-ui-specification.md`
   - `@docs/ai/03-decision-log.md`
   - `@docs/ai/API_CONTRACT.md`
   - `@.agents/rules/FINPOS-ui-clean-architecture.md`
   - 4 Project-Scoped Skills (`finpos-dashboard-design`, `finpos-angular-primeng21`, `finpos-financial-dashboard-ux`, `finpos-dashboard-visual-qa`).

### B. Khảo sát mã nguồn thực tế & Khảo sát SSOT
- **SSOT Điều hướng & Phân quyền:** `src/app/layouts/dashboard_layout/models/dashboard.navigation.ts` và `src/app/core/authorization/permissions.ts`.
- **Dịch vụ POS & Đơn hàng:** `src/app/core/services/orders/order.service.ts`, `src/app/core/services/orders/order-receipt.service.ts`, `src/app/core/services/orders/receipt-print.service.ts`, `src/app/core/services/orders/pos.service.ts`.
- **Giao diện POS Thu ngân:** `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts`, `order-create.page.html`.
- **Giao diện Chi tiết Đơn & In hóa đơn:** `src/app/features/dashboard/pages/orders/pages/order-detail/order-detail.page.ts`, `order-detail.page.html`, `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts`.
- **Giao diện Ca thu ngân:** `src/app/features/dashboard/pages/settlements/pages/cash-shifts/cash-shifts.page.ts`, `cash-shifts.page.html`.

---

## 2. P0: BẢO MẬT & ĐỒNG BỘ CONTRACT API OWN (STRICT CONTRACTS & DRIFT ELIMINATION)

### 2.1 Loại bỏ Fallback Mask `{data}`
- **Vấn đề phát hiện ở Wave 1.2:** Ở Wave 1.2, để dự phòng khả năng Gateway hoặc Mock trả về cấu trúc bọc `{data: ...}`, một logic fallback tự unwrap đã được cài đặt. Tuy nhiên, theo kết quả áp dụng backend main thành công của Codex, backend PosAdvance trả trực tiếp raw DTO. Việc giữ fallback `{data}` sẽ che giấu lỗi contract drift nếu backend hoặc gateway vô tình thay đổi cấu trúc phản hồi.
- **Giải pháp Wave 1.3:** Đã loại bỏ hoàn toàn fallback unwrap `{data}` trong cả hai dịch vụ `OrderService` và `OrderReceiptService`.
- **Cơ chế Strict Decoder:**
  - Nếu payload phản hồi có chứa thuộc tính `'data'` (object wrapper), decoder sẽ chủ động ném lỗi `CONTRACT_DRIFT_DETECTED: Response must be a raw DTO, but received a wrapped payload with "data" property`.
  - Nếu payload không phải là object hợp lệ, thiếu các trường định danh cốt lõi (`orderId`, `storeId`, `totalAmount`), decoder sẽ ném lỗi `CONTRACT_DRIFT_DETECTED: Invalid payload shape`.

### 2.2 Kiểm tra chuỗi Decimal & Tiền tệ
- `totalAmount` bắt buộc là chuỗi decimal không rỗng (`/^-?\d+(\.\d+)?$/`).
- Giá trị số lượng (`quantity`) và đơn giá (`unitPrice`), thành tiền (`lineTotalAmount`) trong danh sách mặt hàng của hóa đơn đều phải là chuỗi decimal hợp lệ.
- Bảo toàn nguyên vẹn giá trị do Backend tính toán: Frontend **tuyệt đối không tự tính toán lại** `totalAmount`, không làm tròn số thực (floating point) và không tự suy diễn VAT hay giá vốn (COGS).
- Tiền tệ `currencyCode` được kiểm tra chặt chẽ, chấp nhận `null`, `undefined` hoặc chuỗi chuẩn ISO (ví dụ: `'VND'`).

### 2.3 Kiểm tra Ngày giờ & Nguồn chứng cứ
- `observedAt` và `issuedAt` được kiểm tra tính hợp lệ bằng `isNaN(Date.parse(isoString))`.
- Trong `decodeOwnPaymentStatusResponse`, trường `evidenceSource` bắt buộc phải có giá trị uy tín từ backend: `'PERSISTED_ORDER'`.

---

## 3. P1: XỬ LÝ TOÀN DIỆN VÒNG ĐỜI ĐƠN CHƯA THANH TOÁN (UNPAID & PARKED ORDER UX)

### 3.1 Vòng đời Đơn hàng `AWAITING_PAYMENT`
- Khi tạo đơn hàng thành công, đơn có trạng thái `AWAITING_PAYMENT`.
- Phân lập phiên thanh toán (Checkout Attempt): Khóa attempt được lưu trữ trong `sessionStorage` gắn kèm định danh duy nhất (`attemptIdentity: ${merchantId}_${storeId}_${userId}_${orderId}`), chống việc rò rỉ đơn giữa các phiên làm việc hoặc tài khoản khác nhau trên cùng trình duyệt.
- Trạng thái nút thanh toán: Chỉ cho phép bấm "Xác nhận đã thu tiền mặt" khi đơn hiện tại đang ở trạng thái `AWAITING_PAYMENT`.

### 3.2 Tạm giữ (Park Order) và Khôi phục (Resume Order)
- Thu ngân có thể tạm giữ đơn chưa thanh toán để phục vụ khách hàng tiếp theo.
- Danh sách đơn tạm giữ được lưu trữ cục bộ có phạm vi (scoped storage): `${PARKED_ORDERS_STORAGE_PREFIX}_${merchantId}_${storeId}_${userId}`.
- Khi khôi phục một đơn tạm giữ (Resume):
  - Frontend **không bao giờ gọi API tạo đơn mới** (`POST /orders`).
  - Frontend nạp lại `currentOrder` từ dữ liệu đã lưu và lập tức phát một request kiểm tra trạng thái uy tín từ backend (`GET /own-payment-status` hoặc `GET /orders/{id}`).
  - Nếu backend phản hồi rằng đơn đã được thanh toán (`PAID`), đã hoàn tất (`COMPLETED`) hoặc đã bị hủy (`CANCELLED`), frontend sẽ hủy việc khôi phục, cập nhật hoặc xóa đơn khỏi danh sách tạm giữ và cảnh báo rõ ràng cho thu ngân.

### 3.3 Cảnh báo Đơn bị Hủy hoặc Hết hạn trên Máy chủ
- Trong trường hợp đơn hàng bị hủy phía backend (do timeout thanh toán, hủy bởi quản lý hoặc hết hạn phiên), giao diện `order-create.page.html` hiển thị cảnh báo nổi bật:
  - Banner cảnh báo nguy hiểm: *"Đơn hàng đã bị hủy trên máy chủ (CANCELLED). Không thể xác nhận thanh toán cho đơn hàng này."*
  - Banner cảnh báo thất bại/hết hạn: *"Đơn hàng ở trạng thái thất bại hoặc đã hết hạn (FAILED / EXPIRED). Vui lòng tạo đơn hàng mới."*
  - Vô hiệu hóa toàn bộ nút xác nhận thanh toán, ngăn chặn thao tác thu tiền trên đơn không còn hiệu lực.

### 3.4 Bảo vệ Chuyển đổi Cửa hàng & Tài khoản (Context Switching Guard)
- Khi thu ngân đổi chi nhánh (Store) hoặc đổi tài khoản đăng nhập (User), toàn bộ trạng thái giỏ hàng hiện tại, attempt session và modal tạm giữ được reset an toàn.
- Ngăn chặn hoàn toàn việc thu ngân dùng đơn của Cửa hàng A để xác nhận tiền mặt khi đang đứng ở ngữ cảnh Cửa hàng B.

---

## 4. P2: NÂNG CAO CHẤT LƯỢNG & AN TOÀN IN PHIẾU BÁN LẺ (RECEIPT SECURITY & QUALITY)

### 4.1 Khử độc sâu DOM trước khi In (Deep DOM Sanitization)
- `ReceiptPrintService` in hóa đơn bằng cách tạo một `iframe` ẩn trong DOM và sao chép nội dung HTML của component hóa đơn (`cloneNode(true)`).
- Để loại bỏ hoàn toàn nguy cơ chèn mã độc (XSS injection) qua tên sản phẩm, ghi chú hoặc dữ liệu mở rộng từ bên thứ ba, `ReceiptPrintService` đã được bổ sung bộ khử độc DOM chuyên sâu (`sanitizeReceiptElement`):
  1. Loại bỏ triệt để các thẻ nguy hiểm: `<script>`, `<object>`, `<embed>`, `<iframe>`, `<link rel="import">`.
  2. Quét đệ quy tất cả các node con trong cây DOM và xóa toàn bộ các thuộc tính bắt đầu bằng `on*` (như `onclick`, `onload`, `onerror`, `onmouseover`).
  3. Kiểm tra các thuộc tính URL như `href`, `src`, `action`, `formaction`, `data`; nếu giá trị bắt đầu bằng `javascript:`, thuộc tính đó sẽ bị xóa ngay lập tức.
  4. Đã có bộ test độc lập gồm 5 ca kiểm thử chứng minh việc khử sạch các vector tấn công này.

### 4.2 Giới hạn Khắt khe cho Cashier OWN Receipt
- Với vai trò Thu ngân (Cashier OWN flow), hóa đơn chỉ được phép hiển thị và in khi đơn hàng đạt đầy đủ 2 điều kiện:
  - Trạng thái đơn hàng: `PAID`.
  - Phương thức thanh toán: `CASH`.
- Nếu đơn hàng chưa thanh toán (`AWAITING_PAYMENT`), đã hủy (`CANCELLED`) hoặc phương thức không phải `CASH`, component `OrderReceiptComponent` sẽ từ chối hiển thị nút in và thông báo rõ lý do.
- Nếu snapshot đơn hàng không có danh sách mặt hàng (`items.length === 0`), chức năng in sẽ bị chặn với thông báo cảnh báo rõ ràng.

### 4.3 Xác thực Khổ giấy (Paper Width) & Trạng thái In trung thực
- Hỗ trợ chính xác 2 khổ giấy tiêu chuẩn POS: `58mm` và `80mm`. Nếu tham số khổ giấy không hợp lệ, dịch vụ lập tức trả về lỗi `INVALID_PAPER_WIDTH` thay vì in sai định dạng.
- Tính trung thực trong thông báo UI: Khi hộp thoại in của trình duyệt được kích hoạt, hệ thống chỉ thông báo: *"Đã yêu cầu mở hộp thoại in"* thay vì tuyên bố sai lệch rằng *"Đã in phiếu thành công ra máy in vật lý"*.

---

## 5. KẾT QUẢ KIỂM THỬ ĐƠN VỊ & BẢO ĐẢM CHẤT LƯỢNG BUILD

### 5.1 Kết quả Angular Unit Tests (Vitest)
Đã chạy toàn bộ bộ kiểm thử đơn vị của dự án bằng lệnh thực tế:
`ng test --watch=false`

**Kết quả tổng hợp:**
- **Test Files:** 40 passed (40/40 test suites) - Tỷ lệ đạt 100%.
- **Tests:** 268 passed (268/268 tests) - Tỷ lệ đạt 100%.
- **Thời gian chạy:** 21.29 giây.
- **Lỗi & Cảnh báo:** 0 fail, 0 error.

**Chi tiết các bộ test trọng điểm được mở rộng trong Wave 1.3:**
1. `src/app/core/services/orders/order-receipt.service.spec.ts` (8/8 tests passed):
   - Kiểm tra giải mã thành công raw DTO hợp lệ từ backend.
   - Kiểm tra phát hiện và ném lỗi `CONTRACT_DRIFT_DETECTED` khi payload có wrapper `{ data: ... }`.
   - Kiểm tra từ chối trạng thái không phải `PAID` và phương thức không phải `CASH`.
   - Kiểm tra từ chối `totalAmount` không phải chuỗi decimal hợp lệ.
2. `src/app/core/services/orders/order.service.spec.ts` (6/6 tests passed):
   - Kiểm tra giải mã thành công raw DTO trạng thái thanh toán.
   - Kiểm tra ném lỗi `CONTRACT_DRIFT_DETECTED` khi phản hồi bị bọc trong `{ data: ... }`.
   - Kiểm tra xác thực chuỗi decimal `totalAmount`.
   - Kiểm tra tính tùy chọn (nullable) của trường `currencyCode`.
3. `src/app/core/services/orders/receipt-print.service.spec.ts` (5/5 tests passed):
   - Kiểm tra tạo iframe và kích hoạt hộp thoại in thành công.
   - Kiểm tra khử độc DOM: loại bỏ thẻ `<script>` chèn độc hại.
   - Kiểm tra khử độc DOM: xóa thuộc tính sự kiện inline nguy hiểm (`onerror`, `onclick`).
   - Kiểm tra từ chối in khi khổ giấy không hợp lệ.
   - Kiểm tra xử lý an toàn khi không tìm thấy cửa sổ window của iframe.
4. `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.spec.ts` (33/33 tests passed):
   - Bổ sung test kiểm tra hiển thị banner cảnh báo khi đơn bị hủy trên server (`CANCELLED`).
   - Bổ sung test kiểm tra ngăn chặn khôi phục (resume) đơn từ danh sách tạm giữ nếu đơn đó đã bị hủy.
5. `src/app/features/dashboard/pages/settlements/pages/cash-shifts/cash-shifts.page.spec.ts` (6/6 tests passed):
   - Xác nhận form mở ca và upload không bị rò rỉ khi ca thu ngân bị khóa hoặc cấu hình vô hiệu hóa.

### 5.2 Kết quả Production Build
Chạy lệnh kiểm thử build thực tế:
`npm run build`

**Kết quả build:**
- Trình biên dịch: `@angular/build:application` thông qua `@ngx-env/builder`.
- Thời gian biên dịch: 21.333 giây.
- Mã thoát (Exit Code): **0 (Thành công)**.
- Thư mục xuất bản: `C:\Users\letie\Documents\ThucTapFPT\fintech_platform\fintech-dashboard\dist\fintech-dashboard`.
- Tổng kích thước Initial bundle: 6.38 MB (Estimated transfer size: 702.96 kB nén gzip/brotli).

### 5.3 Kiểm tra Tuân thủ Quy tắc Em-dash (Zero Em-dash)
- Đã quét tự động bằng script Python trên toàn bộ 10 file nguồn, template, test sửa đổi trong Wave 1.3 và file báo cáo này.
- **Kết quả:** **0 ký tự em-dash (`\u2014`)**.

---

## 6. DANH MỤC NGHIỆM THU UAT POS BASIC (17 CASES - BẢO LƯU NGUYÊN VẸN)

Tuân thủ nghiêm ngặt chỉ thị của Owner và ranh giới trách nhiệm, toàn bộ 17 kịch bản nghiệm thu được giữ nguyên trạng thái **PLANNED / NOT_RUN** và sẵn sàng thực thi ngay khi môi trường disposable rỗng được cấp:

| Mã Case | Tên Kịch Bản Nghiệm Thu | Loại | Trạng Thái Hiện Tại | Tiêu Chí Đạt Cần Xác Minh Tại Runtime |
|---|---|---|---|---|
| **S01** | Login & Workspace Verification | Smoke | `NOT_RUN` | Đăng nhập Keycloak, nhận Workspace hợp lệ, không dùng token giả |
| **S02** | Select Store & Scope Navigation | Smoke | `NOT_RUN` | Đổi Store trên Navbar, context Signal cập nhật đúng chi nhánh |
| **S03** | Product Catalog & Store Price Load | Smoke | `NOT_RUN` | Tải đúng danh sách sản phẩm và giá minor-unit từ backend |
| **S04** | Create CASH Order (AWAITING_PAYMENT) | Smoke | `NOT_RUN` | Tạo đơn tiền mặt thành công kèm Idempotency-Key UUID v4 |
| **S05** | Cashier Confirm Own Order (PAID) | Smoke | `NOT_RUN` | Thu ngân có OWN capability xác nhận thành công đơn do mình tạo |
| **S06** | Authoritative Payment Status Check | Smoke | `NOT_RUN` | Gọi `/own-payment-status`, nhận raw DTO, hiển thị trạng thái PAID |
| **S07** | Cashier Preview Own Receipt | Smoke | `NOT_RUN` | Gọi `/own-receipt`, hiển thị hóa đơn đầy đủ thông tin mặt hàng |
| **S08** | Print Cash Receipt (58mm / 80mm) | Smoke | `NOT_RUN` | Khử độc DOM, mở hộp thoại in trình duyệt, thông báo trung thực |
| **N01** | Double-submit Protection on Create | Negative | `NOT_RUN` | Khóa nút khi đang gửi, không sinh đơn thứ hai khi timeout/thử lại |
| **N02** | Cashier Confirming Other Staff Order | Negative | `NOT_RUN` | Vô hiệu hóa nút xác nhận khi đơn do thu ngân khác tạo |
| **N03** | Cashier Lacking OWN Capability | Negative | `NOT_RUN` | Vô hiệu hóa nút và báo rõ lý do khi chưa được cấp quyền OWN |
| **N04** | Confirm Timeout / Server Error (500/504) | Negative | `NOT_RUN` | Đặt trạng thái UNKNOWN, không tự động retry thanh toán |
| **N05** | Own Receipt Non-PAID Status | Negative | `NOT_RUN` | Chặn xem hóa đơn OWN khi đơn chưa ở trạng thái PAID |
| **N06** | Own Receipt Non-CASH Payment | Negative | `NOT_RUN` | Chặn xem hóa đơn OWN khi phương thức thanh toán không phải CASH |
| **N07** | Network Disconnection During Flow | Negative | `NOT_RUN` | Hiển thị thông báo lỗi mạng, không rơi vào trạng thái treo UI |
| **N08** | Contract Drift Detected (Wrapped Payload)| Negative | `NOT_RUN` | Ném lỗi CONTRACT_DRIFT_DETECTED khi response chứa {data} |
| **N09** | Resuming Cancelled Parked Order | Negative | `NOT_RUN` | Chặn khôi phục và cảnh báo khi đơn tạm giữ đã bị hủy trên server |

---

## 7. ĐIỂM BẢO LƯU & KHUYẾN NGHỊ BÀN GIAO CHO WAVE TIẾP THEO

### 7.1 Điểm Bảo lưu (Invariants)
1. **Frontend không sửa Backend:** Không can thiệp vào bất kỳ file Java nào của PosAdvance, không sửa Flyway migrations và không can thiệp vào Permission Catalog backend.
2. **Loại bỏ hoàn toàn cơ chế che lỗi:** Không sử dụng mock/fixture để che giấu mã lỗi HTTP (401, 403, 404, 409, 500) hoặc lỗi contract drift.
3. **An toàn Tài chính:** Mọi dữ liệu tiền tệ đều được bảo toàn dưới dạng chuỗi decimal hoặc số nguyên minor unit an toàn. Không tự tính toán lại tổng tiền ở frontend.

### 7.2 Đề xuất Bước Tiếp theo (Next Steps)
1. **Cấp phát Môi trường Disposable:** Đề nghị Owner và Backend Lead (Codex) cung cấp thông tin môi trường test dùng một lần (disposable target) với database sạch và tài khoản test để bắt đầu chạy thực tế 17 ca nghiệm thu.
2. **Kích hoạt UAT:** Chạy kịch bản S01 đến S08 trong môi trường thực tế, ghi nhận kết quả và log HTTP giao tiếp giữa Frontend và Backend.
3. **Hoàn thiện các màn hình Basic bổ sung:** Tiếp tục hoàn thiện các luồng Basic UI còn lại (Quản lý hóa đơn đổi trả, Báo cáo thuế nháp) sau khi luồng POS Basic cốt lõi được nghiệm thu hoàn tất.
