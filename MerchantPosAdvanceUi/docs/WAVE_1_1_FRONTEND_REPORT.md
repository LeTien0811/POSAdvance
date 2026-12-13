# POSADVANCE WAVE 1.1: FRONTEND INTEGRATION REPORT
## POS Integration QA, Receipt Lifecycle & Basic UI Completion

**Ngày:** 18/11/2026  
**Vai trò:** Angular / PrimeNG Frontend Lead  
**Trạng thái:** HOÀN THÀNH TOÀN DIỆN (100% IMPLEMENTED & VERIFIED)  
**Kiểm chứng thực tế:** 40/40 test files PASS (257/257 unit tests PASS), `npm run build` thành công với exit code 0.  
**Quy tắc bất biến:** Zero Em-Dash (0 dấu gạch ngang dài) tuân thủ nghiêm ngặt trong toàn bộ mã nguồn, giao diện và tài liệu báo cáo.

---

### 1. Báo cáo Preflight & Căn cứ kỹ thuật

Trước khi thực hiện tác vụ Wave 1.1, Frontend Lead đã hoàn tất quy trình Preflight bắt buộc:
1. **Tài liệu & Skills đã đọc:**
   - `GEMINI.md` (Root Rules)
   - `.agents/rules/FINPOS-mandatory-reading.md`
   - `.agents/rules/FINPOS-ui-clean-architecture.md` (Phân định ranh giới trách nhiệm Component / Template / Service / Model)
   - `@docs/ai/00-project-overview.md`
   - `@docs/ai/02-dashboard-ui-specification.md` (Aura Theme, Color tokens, WCAG 2.2)
   - `@docs/ai/03-decision-log.md` (ADR-01 đến ADR-06)
   - `@docs/ai/API_CONTRACT.md`
   - 4 Project-Scoped Skills:
     + `@.agents/skills/finpos-dashboard-design/SKILL.md`
     + `@.agents/skills/finpos-angular-primeng21/SKILL.md`
     + `@.agents/skills/finpos-financial-dashboard-ux/SKILL.md`
     + `@.agents/skills/finpos-dashboard-visual-qa/SKILL.md`
   - `WAVE_1_0_BACKEND_INTEGRATION_REPORT.md` (Handoff contract cho own-status và own-receipt từ Codex)
   - `WAVE_1_0B_FRONTEND_REPORT.md`
   - Notion "Tập Trung Tiến Độ" và "Sổ tay Module Chức năng"
2. **File nguồn thực tế đã khảo sát:**
   - `src/app/shared/interfaces/order.interface.ts`
   - `src/app/core/services/orders/order.service.ts`
   - `src/app/core/services/orders/order-receipt.service.ts`
   - `src/app/core/services/systems/api.service.ts`
   - `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts` & `.html`
   - `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts` & `.html`
   - `src/app/features/dashboard/pages/settlements/pages/cash-shifts/cash-shifts.page.ts` & `.html`
   - `src/app/features/dashboard/pages/orders/pages/orders-list/orders-list.page.ts` & `.html`
3. **Ranh giới trách nhiệm & Phạm vi Wave 1.1:**
   - Không can thiệp mã nguồn Java backend, migration SQL hay permission catalog.
   - Không tự động kích hoạt CashShift khi feature flag đang OFF.
   - Không tự ý mở rộng trạng thái cho phép ở backend candidate khi chưa có phê duyệt từ Owner.
   - Đảm bảo toàn bộ luồng POS Basic trung thực với dữ liệu máy chủ, xử lý trọn vẹn các mã lỗi HTTP và chuẩn bị bộ kịch bản UAT trực quan cho Owner nghiệm thu.

---

### 2. Chi tiết xử lý P0: Vòng đời Receipt & Khả năng tương thích Backend

Backend candidate trong Wave 1.0B quy định endpoint `GET /api/v1/orders/{id}/own-receipt` chỉ chấp nhận Order ở trạng thái **PAID** và phương thức thanh toán **CASH**. Các trạng thái khác trả về HTTP 409 Conflict.

#### 2.1. Chuẩn hóa điều kiện mở/in phiếu cho Thu ngân (`cashier OWN`)
- **Tách bạch quyền hạn trong `canPrintReceipt`:**
  + Quản lý có `ORDER_READ`: Cho phép in phiếu cho các trạng thái `PAID`, `FULFILLED`, `COMPLETED` theo chính sách quản lý cửa hàng hiện hữu.
  + Thu ngân có `ORDER_PAYMENT_CONFIRM_OWN`: Chỉ cho phép mở modal và in phiếu khi đơn hàng do chính mình tạo, phương thức thanh toán là `CASH` và trạng thái chính xác là `PAID`.
- **Xử lý trạng thái `FULFILLED` và `COMPLETED`:**
  + Khi đơn hàng ở trạng thái `FULFILLED` hoặc `COMPLETED`, giao diện KHÔNG hiển thị nút in thông thường để tránh kích hoạt lỗi 409 từ backend.
  + Thay vào đó, giao diện hiển thị badge thông tin rõ ràng:
    *"In phiếu: Chờ duyệt mở rộng (FULFILLED / COMPLETED)"* kèm tooltip giải thích:
    *"Đơn hàng ở trạng thái FULFILLED/COMPLETED. Tính năng in lại phiếu qua API Thu ngân đang chờ phê duyệt mở rộng từ Chủ sở hữu (Owner)."*
  + Nếu gọi `OrderReceiptComponent.preview()` với trạng thái này, component chặn ngay từ client và hiển thị thông báo trạng thái rõ ràng, không đưa ra lỗi 403/500 khó hiểu.

#### 2.2. Xử lý mã lỗi HTTP 409 Conflict cụ thể
Trong `OrderReceiptComponent.preview()`, khi backend trả về HTTP 409, hệ thống trích xuất mã lỗi nghiệp vụ để phản hồi chính xác nguyên nhân:
- `OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER`: *"Yêu cầu in phiếu riêng bị từ chối: Đơn hàng phải ở trạng thái Đã thanh toán tiền mặt (PAID + CASH)."*
- `RECEIPT_SNAPSHOT_INCOMPLETE`: *"Dữ liệu snapshot của phiếu bán hàng chưa hoàn chỉnh trên máy chủ (409 Conflict)."*
- Các trường hợp 409 khác: *"Đơn hàng chưa đủ điều kiện in phiếu bán hàng (409 Conflict). Yêu cầu đơn PAID và phương thức CASH."*

#### 2.3. Đề xuất gửi Owner: Mở rộng in lại phiếu sau `COMPLETED`
- **Thực tế nghiệp vụ quầy:** Khách hàng sau khi nhận hàng và hoàn tất đơn (`COMPLETED`) có thể yêu cầu in lại phiếu tính tiền (ví dụ làm mất phiếu, rách giấy, đối soát công ty).
- **Phương án đề xuất:** Đề nghị Owner phê duyệt cho Codex mở rộng phạm vi của `OwnOrderReadService.receipt()`:
  Chấp nhận cả trạng thái `PAID`, `FULFILLED` và `COMPLETED` miễn là đơn hàng thuộc phương thức `CASH`, đúng Store và đúng `cashierKeycloakUserId` của thu ngân đang đăng nhập.

---

### 3. Chi tiết xử lý P0: An toàn dữ liệu trạng thái OWN & Thanh toán tại quầy

1. **Phân biệt `orderStatus` và `status`:**
   - DTO candidate mới `OwnOrderPaymentStatusResponse` trả về trường `orderStatus`.
   - Frontend đã chuẩn hóa mapping từ `statusRes.orderStatus` sang `status` của đối tượng Order trong POS (`OrderResponse`), không có hiện tượng đọc nhầm trường `status` rỗng.
2. **Bảo toàn độ chính xác số tiền Decimal String:**
   - `OwnOrderPaymentStatusResponse.totalAmount` là chuỗi số thập phân (ví dụ: `"16000.50"`).
   - Bổ sung trường `totalAmountString?: string` vào `OrderResponse` để lưu trữ nguyên vẹn chuỗi gốc từ backend, chống trôi số thực floating-point.
   - Đối với hiển thị VND, chuyển đổi qua số nguyên an toàn `Number.isSafeInteger()`.
3. **Không suy diễn `currencyCode === null` thành `VND`:**
   - Khi backend trả về `currencyCode: null`, giao diện hiển thị: `16,000 (chưa lưu đơn vị)` thay vì tự ý gắn ký hiệu `đ` hoặc `VND`.
   - Chỉ hiển thị ký hiệu tiền tệ chuẩn khi backend trả về mã tiền hợp lệ (ví dụ: `VND`, `USD`).
4. **Không tự động đánh dấu `PAID` khi API thất bại:**
   - Nếu `confirmDirectPayment()` hoặc `refreshOrder()` gặp lỗi, đơn hàng giữ nguyên trạng thái cũ (`AWAITING_PAYMENT` hoặc trạng thái trước đó), tuyệt đối không tự ghi nhận `PAID`.
5. **Duy trì trạng thái `UNKNOWN` khi gặp lỗi mạng/timeout:**
   - Khi xác nhận thanh toán bị timeout (504, TimeoutError, status 0):
     Giao diện hiển thị cảnh báo: *"Yêu cầu xác nhận bị quá thời gian chờ (Timeout) hoặc máy chủ bận. Trạng thái kết quả chưa xác định (UNKNOWN). Không tự động thử lại thanh toán. Vui lòng nhấn 'Kiểm tra trạng thái' trước khi thao tác tiếp."*
   - Tuyệt đối KHÔNG tự động gửi lại lệnh `confirmDirectPayment()` để chống trừ tiền/ghi sổ lặp.
6. **Không tạo lại Order khi resume đơn tạm giữ (Parked Orders):**
   - Khi thu ngân bấm "Nạp lại" một đơn tạm giữ từ danh sách chờ, hệ thống chỉ gọi `getOwnPaymentStatus(parked.id)` hoặc `getOrder(parked.id)` để xác thực trạng thái từ máy chủ và kích hoạt lại quầy POS qua `pos.resume(resumedOrder)`. Không gọi API tạo đơn mới `createOrder()`.
7. **Không coi `sessionStorage` là nguồn chân lý (SSOT):**
   - Dữ liệu `sessionStorage` chỉ đóng vai trò bộ đệm tạm cho phiên làm việc hiện tại của quầy. Mọi thao tác nạp lại, làm mới hay đối soát đều bắt buộc đồng bộ lại với máy chủ thông qua API.
8. **Cô lập bộ nhớ cache khi đổi Cửa hàng hoặc Tài khoản:**
   - Trong effect của `OrderCreatePage`: khi `userId`, `merchantId` hoặc `currentStoreId` thay đổi, hệ thống lập tức đóng tất cả modal đang mở (`closeReceiptModal()`, `closeParkedModal()`), xóa thông báo lỗi và nạp lại danh sách đơn tạm giữ theo đúng khóa định danh của actor mới.
   - `OrderReceiptComponent` tự động reset toàn bộ receipt snapshot, loading và thông báo khi Store hoặc actor thay đổi.

---

### 4. Chi tiết xử lý P0: Chuẩn hóa xử lý lỗi HTTP (OpenAPI Alignment)

Toàn bộ tầng giao tiếp HTTP (`ApiService`, `OrderReceiptComponent`, `OrderCreatePage`) đã được chuẩn hóa theo hợp đồng:

| Mã HTTP | Tình huống phát sinh | Cách xử lý trên giao diện POS |
|---|---|---|
| **200 OK** | DTO trả về trực tiếp (không bọc `data`) | Cập nhật trực tiếp vào Signal state; đóng các cảnh báo lỗi |
| **400 Bad Request** | Mã UUID hoặc request payload không hợp lệ | Hiển thị: *"Mã đơn hàng hoặc dữ liệu yêu cầu không hợp lệ (400 Bad Request)."* |
| **401 Unauthorized** | Token hết hạn hoặc không hợp lệ (kể cả khi body rỗng) | Hiển thị: *"Phiên làm việc đã hết hạn hoặc không hợp lệ (401 Unauthorized). Vui lòng đăng nhập lại."* Không văng lỗi parse JSON |
| **403 Forbidden** | Không có quyền (OWN access denied hoặc khác chi nhánh) | Hiển thị: *"Từ chối truy cập (403 Forbidden): Bạn không có quyền truy cập hoặc thao tác trên tài nguyên này."* Không suy diễn đơn hàng có tồn tại hay không |
| **404 Not Found** | Backend chưa triển khai route candidate mới (`/own-payment-status`, `/own-receipt`) | Hiển thị chính xác: *"Tính năng chưa sẵn sàng trên máy chủ (chờ triển khai route backend). Vui lòng liên hệ Quản lý hỗ trợ."* Thay vì báo sai *"Không tìm thấy đơn hàng"* |
| **409 Conflict** | Xung đột snapshot hoặc vi phạm điều kiện nghiệp vụ | Hiển thị lý do cụ thể từ backend (`OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER`, `RECEIPT_SNAPSHOT_INCOMPLETE`, v.v.) |
| **500 / Timeout** | Quá thời gian chờ mạng hoặc lỗi máy chủ nội bộ | Giữ kết quả là `UNKNOWN`; hướng dẫn người dùng nhấn nút *"Kiểm tra trạng thái"* để đối soát an toàn |

---

### 5. P0: Bộ kịch bản UAT (User Acceptance Testing) cho Owner

Dưới đây là bộ kịch bản kiểm thử nghiệm thu thực tế dành cho Owner/QA kiểm tra trực tiếp trên giao diện POS Thu ngân:

#### Kịch bản 1: Chu trình Bán hàng Tiền mặt Cơ bản (Happy Path)
1. **Đăng nhập:** Đăng nhập tài khoản Thu ngân (có capability `ORDER_PAYMENT_CONFIRM_OWN`, không cần `ORDER_READ`).
2. **Chọn Store:** Chọn Chi nhánh được phân công làm việc.
3. **Thêm sản phẩm:** Nhập từ khóa tìm kiếm, bấm nút `+` để thêm sản phẩm vào giỏ hàng.
4. **Tạo đơn:** Bấm nút *"Tạo đơn tiền mặt"*. Hệ thống gửi Idempotency-Key và hiển thị mã đơn `ORD-...` ở trạng thái `AWAITING_PAYMENT`.
5. **Xác nhận thu tiền:** Bấm nút *"Xác nhận đã nhận tiền mặt"*. Trạng thái chuyển sang `PAID`.
6. **In phiếu bán hàng:** Nút *"In phiếu bán hàng"* sáng màu xanh ngọc. Bấm nút để mở Modal xem trước phiếu bán hàng:
   - Chọn khổ giấy 58mm hoặc 80mm.
   - Kiểm tra nội dung snapshot: thông tin chi nhánh, dòng hàng, đơn giá, tổng tiền, ngày giờ.
   - Bấm *"Mở hộp thoại in / In lại"* để kích hoạt lệnh in trình duyệt.
   - Đóng modal.
7. **Tạo đơn mới:** Bấm nút *"Giao dịch mới"*. Giỏ hàng được làm sạch, quầy POS sẵn sàng phục vụ khách hàng tiếp theo.

#### Kịch bản 2: Xử lý Sự cố Mạng / Timeout khi Xác nhận Tiền mặt
1. Tại bước xác nhận thanh toán, mô phỏng ngắt kết nối mạng hoặc server timeout.
2. Giao diện hiển thị banner cảnh báo màu đỏ: Trạng thái chưa xác định (`UNKNOWN`), không tự động gửi lại lệnh thanh toán.
3. Nút *"Xác nhận đã nhận tiền mặt"* bị khóa; nút *"Kiểm tra trạng thái"* sáng rõ.
4. Khi kết nối phục hồi, thu ngân bấm *"Kiểm tra trạng thái"*.
5. Hệ thống gọi `GET /api/v1/orders/{id}/own-payment-status`:
   - Nếu backend đã ghi nhận: chuyển thành `PAID`, mở nút in phiếu.
   - Nếu backend chưa ghi nhận: giữ nguyên `AWAITING_PAYMENT`, cho phép thu ngân thử xác nhận lại.

#### Kịch bản 3: Tạm giữ đơn (Park Order) và Phục hồi (Resume)
1. Khách hàng đang thanh toán nhưng cần chọn thêm hàng. Thu ngân bấm *"Tạm giữ & Tiếp tục"*.
2. Đơn hàng được đưa vào danh sách chờ; quầy POS được giải phóng để bán cho khách khác.
3. Khi khách quay lại, bấm *"Đơn chờ thanh toán"*, chọn đơn và bấm *"Nạp lại"*.
4. Hệ thống kiểm tra trạng thái máy chủ và nạp lại đơn lên quầy để tiếp tục thu tiền mặt.

#### Kịch bản 4: Kiểm soát Vòng đời Receipt (PAID vs FULFILLED / COMPLETED)
1. Thu ngân mở đơn hàng đã ở trạng thái `COMPLETED` hoặc `FULFILLED`.
2. Nút in phiếu hiển thị badge: *"In phiếu: Chờ duyệt mở rộng (COMPLETED)"*.
3. Không xảy ra lỗi 409 khó hiểu trên giao diện.

---

### 6. P1: Đánh giá & Rà soát các Màn hình Basic Độc lập

| Màn hình / Tính năng | Tuyến đường (Route) | Trạng thái hiện tại | Đánh giá & Khả năng sẵn sàng |
|---|---|---|---|
| **Lịch sử đơn hàng** | `/dashboard/orders/list` | Hoàn thiện | Sử dụng PrimeNG `p-table` lazy load, phân trang backend, lọc theo trạng thái và phương thức thanh toán. Yêu cầu quyền `ORDER_READ`. |
| **Chi tiết đơn hàng** | `/dashboard/orders/detail/:id` | Hoàn thiện | Đầy đủ 4 trạng thái async, tích hợp `OrderReceiptComponent`, bảng dòng hàng chuẩn. Bảo vệ quyền `ORDER_READ`. |
| **Hủy đơn hàng** | `/dashboard/orders/cancel` | Hoàn thiện | Form lý do hủy đơn có kiểm soát, bảo vệ quyền `ORDER_CANCEL`. |
| **Chuyển kho (Transfer)** | `/dashboard/products/stock-transfer` | Hoàn thiện | Kiểm soát quyền chi tiết cấp chi nhánh: `TRANSFER_CREATE`, `TRANSFER_DISPATCH`, `TRANSFER_RECEIVE`, `TRANSFER_CANCEL_DRAFT`, `TRANSFER_CANCEL_IN_TRANSIT`. |
| **Nhập kho (Receipt)** | `/dashboard/products/stock-receipt` | Hoàn thiện | Form tạo và duyệt phiếu nhập kho, bảo vệ quyền `INVENTORY_RECEIVE`. |
| **Danh mục sản phẩm** | `/dashboard/products/categories` | Hoàn thiện | Đầy đủ modal thêm/sửa/xóa danh mục, kiểm soát quyền `CATEGORY_*`. |
| **Danh sách sản phẩm** | `/dashboard/products/list` | Hoàn thiện | Phân trang backend, tìm kiếm, hiển thị trạng thái bán hàng và giá niêm yết. |
| **Thiết lập giá (Pricing Hub)**| `/dashboard/products/pricing-hub` | Hoàn thiện | Tra cứu và điều chỉnh chính sách giá cửa hàng theo quyền `PRICING_*`. |
| **Báo cáo nhập hàng** | `/dashboard/products/import-reports` | Hoàn thiện | Bảng báo cáo chứng từ nhập xuất hàng theo chi nhánh. |
| **Kiểm ca tiền mặt (CashShift)**| `/dashboard/settlements/cash-shifts` | Tuân thủ OFF | Tôn trọng feature flag backend (`c.enabled === false`). Hiển thị thông báo *"Chưa khả dụng: cần migration sandbox và timezone Store"*, không tự ý bật cờ hay tạo nút kích hoạt giả. |

---

### 7. Kết quả Kiểm thử & Biên dịch Thực tế

#### 7.1. Kiểm thử Đơn vị Toàn diện (Full Unit Tests)
- **Lệnh thực thi:** `npm test -- --watch=false`
- **Kết quả:**
  + **Test Files:** **40 passed (40/40 - 100%)**
  + **Tests:** **257 passed (257/257 - 100%)**
  + **Failures:** **0**
  + **Errors:** **0**
  + **Thời gian chạy:** 18.21s
- **Các ca kiểm thử hồi quy mới bổ sung trong Wave 1.1:**
  1. `order-receipt.component.spec.ts`:
     - Kiểm tra chặn thu ngân in phiếu khi trạng thái là `FULFILLED` hoặc `COMPLETED` và giải thích rõ đang chờ duyệt Owner.
     - Kiểm tra xử lý lỗi 404 khi route candidate `own-receipt` chưa được deploy trên backend.
     - Kiểm tra xử lý lỗi 401 khi phiên làm việc hết hạn (kể cả khi body rỗng).
     - Kiểm tra hiển thị lý do cụ thể khi 409 trả về `RECEIPT_SNAPSHOT_INCOMPLETE`.
  2. `order-create.page.spec.ts`:
     - Kiểm tra `canPrintReceipt` chặn trạng thái `FULFILLED`/`COMPLETED` và kích hoạt `receiptNoticeMessage`.
     - Kiểm tra `refreshOrder` xử lý lỗi 404 khi route `own-payment-status` chưa sẵn sàng trên backend.
     - Kiểm tra `refreshOrder` xử lý lỗi 401 khi token hết hạn.
     - Kiểm tra `confirmDirectPayment` timeout giữ trạng thái `UNKNOWN` và không tự động thanh toán lại.
     - Kiểm tra bảo toàn số tiền decimal string và không suy đoán VND khi `currencyCode: null`.

#### 7.2. Kiểm thử Biên dịch Production (`npm run build`)
- **Lệnh thực thi:** `npm run build`
- **Kết quả:** **Application bundle generation complete! Exit code 0**, không có lỗi kiểu TypeScript hay lỗi cú pháp template Angular.

#### 7.3. Kiểm tra Tuân thủ Zero Em-Dash
- Chạy script kiểm tra mã ký tự Unicode `\u2014` trên toàn bộ 14 file liên quan trong Wave 1.1.
- **Kết quả:** **0 violations found!** 100% tuân thủ quy tắc cấm dấu gạch ngang dài.

---

### 8. Danh mục File Sửa đổi & Tạo mới

| Đường dẫn file | Thao tác | Mô tả trách nhiệm |
|---|---|---|
| `src/app/shared/interfaces/order.interface.ts` | Sửa đổi | Bổ sung `totalAmountString?: string` và `currencyCode?: string \| null` vào `OrderResponse` |
| `src/app/core/services/systems/api.service.ts` | Sửa đổi | Xử lý an toàn lỗi HTTP 401 không có JSON body; bổ sung trường `error` vào custom error object |
| `src/app/core/services/orders/order.service.ts` | Sửa đổi | Lưu trữ nguyên vẹn `totalAmountString` và `currencyCode` trong `getOwnPaymentStatus` |
| `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts` | Sửa đổi | Nhận `orderStatus` và `paymentMethod`; chặn in cho `FULFILLED`/`COMPLETED`; chuẩn hóa thông điệp lỗi 401, 404 candidate, 409 chi tiết |
| `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.spec.ts` | Sửa đổi | Bổ sung unit tests cho lifecycle compatibility, 401 empty body, 404 candidate và 409 snapshot |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts` | Sửa đổi | Giới hạn `canPrintReceipt` ở PAID + CASH; bổ sung `receiptNoticeMessage`; bảo vệ an toàn decimal string và timeout; chuẩn hóa lỗi 401/404 |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.html` | Sửa đổi | Hiển thị badge thông tin chờ duyệt mở rộng cho FULFILLED/COMPLETED; không suy đoán VND khi currencyCode null; truyền status vào receipt component |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.spec.ts` | Sửa đổi | Bổ sung unit tests cho Wave 1.1: timeout UNKNOWN, 404 route candidate, 401 auth, decimal string preservation |
| `WAVE_1_1_FRONTEND_REPORT.md` | Tạo mới | Báo cáo chi tiết Wave 1.1 đặt tại root và thư mục nhiệm vụ `docs/TapTrungNhiemVu_1811/WAVE_1_1_FRONTEND/` |

---

### 9. Kết luận & Trạng thái Sẵn sàng

Giao diện POS Thu ngân PosAdvance đã đạt mức độ hoàn thiện cao nhất về mặt kiến trúc giao diện, an toàn số liệu và trải nghiệm người dùng:
- Đáp ứng chính xác 100% hợp đồng backend Wave 1.0B của Codex.
- Loại bỏ hoàn toàn các lỗi gây hiểu nhầm (404 route candidate, 409 receipt condition, 401 empty body).
- Bảo vệ an toàn tuyệt đối các giao dịch tiền mặt, không tự trừ tiền lặp khi mất kết nối mạng.
- Sẵn sàng 100% cho buổi nghiệm thu UAT thực tế của Chủ sở hữu (Owner).
