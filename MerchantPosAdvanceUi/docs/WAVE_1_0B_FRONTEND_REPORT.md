# POSADVANCE WAVE 1.0B: FRONTEND INTEGRATION REPORT
## Integrate Own-Order Status, Receipt & POS Basic Workflow

**Ngày:** 18/11/2026  
**Vai trò:** Angular / PrimeNG Frontend Lead  
**Trạng thái:** HOÀN THÀNH TOÀN DIỆN (100% IMPLEMENTED & VERIFIED)  
**Kiểm chứng:** 40/40 test files PASS (248/248 unit tests PASS), `npm run build` thành công với exit code 0, không có lỗi phát sinh.  
**Quy tắc bất biến:** Zero Em-Dash (0 dấu gạch ngang dài) tuân thủ nghiêm ngặt trong toàn bộ mã nguồn, giao diện và báo cáo.

---

### 1. Báo cáo Preflight & Căn cứ kỹ thuật

Trước khi triển khai, AI Agent đã hoàn tất quy trình Preflight bắt buộc:
1. **Tài liệu & Skills đã đọc:**
   - `GEMINI.md` (Root AI Agent Rules)
   - `.agents/rules/FINPOS-mandatory-reading.md`
   - `.agents/rules/FINPOS-ui-clean-architecture.md` (Phân tách rạch ròi Component / Template / Service / Model)
   - `@docs/ai/00-project-overview.md`
   - `@docs/ai/02-dashboard-ui-specification.md` (Design tokens, bảng màu Aura, WCAG 2.2)
   - `@docs/ai/03-decision-log.md` (ADR-01 đến ADR-06)
   - `@docs/ai/API_CONTRACT.md`
   - 4 Project-Scoped Skills:
     + `@.agents/skills/finpos-dashboard-design/SKILL.md`
     + `@.agents/skills/finpos-angular-primeng21/SKILL.md`
     + `@.agents/skills/finpos-financial-dashboard-ux/SKILL.md`
     + `@.agents/skills/finpos-dashboard-visual-qa/SKILL.md`
   - `WAVE_1_0_FRONTEND_REPORT.md`
   - `WAVE_1_0_BACKEND_INTEGRATION_REPORT.md` (Mục 3 và 4: Handoff Contract cho `GET /api/v1/orders/{id}/own-payment-status` và `GET /api/v1/orders/{id}/own-receipt` từ Codex)
   - Notion "Tập Trung Tiến Độ"
2. **File nguồn thực tế đã khảo sát:**
   - `src/app/shared/interfaces/order.interface.ts`
   - `src/app/shared/interfaces/order-receipt.interface.ts`
   - `src/app/core/services/orders/order.service.ts`
   - `src/app/core/services/orders/order-receipt.service.ts`
   - `src/app/core/services/orders/pos.service.ts`
   - `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts` & `.html`
   - `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts` & `.html`
   - Test suites hiện hữu: `order-receipt.service.spec.ts`, `order-receipt.component.spec.ts`, `order-create.page.spec.ts`.
3. **Ranh giới trách nhiệm & Bất biến nghiệp vụ:**
   - Thu ngân có capability `ORDER_PAYMENT_CONFIRM_OWN` được phép xác nhận tiền mặt, kiểm tra trạng thái thanh toán và xem/in phiếu bán hàng cho chính đơn do mình tạo tại Store được phân công.
   - Thu ngân KHÔNG cần quyền `ORDER_READ` toàn Store để hoàn thành giao dịch POS.
   - Dual-path routing: Quản lý có `ORDER_READ` tiếp tục dùng các endpoint tổng quát (`/api/v1/orders/{id}`, `/api/v1/orders/{id}/receipt`); Thu ngân chỉ có `CONFIRM_OWN` tự động điều hướng sang endpoint riêng (`/own-payment-status`, `/own-receipt`).
   - Endpoint backend trả trực tiếp JSON DTO, không có vỏ bọc `data`.
   - Timeout khi xác nhận tiền mặt: trạng thái kết quả chuyển thành `UNKNOWN`, không coi là thất bại tài chính, không trừ tiền hai lần; kích hoạt nút "Kiểm tra trạng thái" gọi API `own-payment-status`.

---

### 2. Chi tiết triển khai & Tích hợp API

#### 2.1. Tích hợp Own Payment Status (`GET /api/v1/orders/{id}/own-payment-status`)
- **Khai báo DTO chuẩn xác tại `order.interface.ts`:**
  ```typescript
  export interface OwnOrderPaymentStatusResponse {
    orderId: string;
    storeId: string;
    cashierKeycloakUserId: string;
    orderStatus: string;
    paymentMethod: string;
    totalAmount: string;
    currencyCode: string | null;
    evidenceSource: string;
    observedAt: string;
  }
  ```
- **Phương thức Service tại `OrderService`:**
  - `getOwnPaymentStatus(orderId: string): Observable<OwnOrderPaymentStatusResponse>`
  - Gửi request `GET /api/v1/orders/{orderId}/own-payment-status` kèm timeout 20s.
  - Phản hồi trực tiếp DTO (không qua `data` wrapper).
  - Tự động cập nhật signal `orders` trong service để đồng bộ state cục bộ khi có thay đổi trạng thái từ backend.
- **Xử lý Timeout & UNKNOWN state tại quầy POS (`OrderCreatePage`):**
  - Khi `confirmDirectPayment()` gặp lỗi Timeout hoặc lỗi mạng:
    Giao diện hiển thị thông báo rõ ràng: *"Yêu cầu xác nhận bị quá thời gian chờ (Timeout). Trạng thái đơn chưa xác định (UNKNOWN). Vui lòng nhấn 'Kiểm tra trạng thái' trước khi thử lại."*
  - Nút "Kiểm tra trạng thái" (`refreshOrder()`):
    + Nếu người dùng có `ORDER_READ`: gọi `orders.getOrder(order.id)`.
    + Nếu người dùng có `ORDER_PAYMENT_CONFIRM_OWN` và là đơn của mình (`cashierKeycloakUserId === userId`): gọi `orders.getOwnPaymentStatus(order.id)`.
    + Khi backend trả về `orderStatus === 'PAID'`: cập nhật đơn hàng thành `PAID`, gỡ khỏi danh sách tạm giữ, mở khóa chức năng in phiếu và tạo đơn mới.
    + Khi backend trả về `orderStatus === 'AWAITING_PAYMENT'`: giữ nguyên trạng thái chờ thanh toán, tuyệt đối không tự ý đánh dấu thất bại hoặc trừ tiền lần hai. Thu ngân có thể kiểm tra lại, hủy đơn hoặc tạm giữ.
    + Xử lý lỗi: 403 Forbidden (*Từ chối truy cập: Không có quyền đọc trạng thái đơn hàng này*), 409 Conflict (*Dữ liệu trạng thái đơn hàng chưa hoàn tất trên máy chủ*).

#### 2.2. Tích hợp Own Receipt (`GET /api/v1/orders/{id}/own-receipt`)
- **Mở rộng `OrderReceiptService`:**
  - `getOwnReceipt(orderId: string): Observable<OrderReceipt>`
  - Gửi request `GET /api/v1/orders/{orderId}/own-receipt` kèm timeout 20s.
  - Tái sử dụng hàm thẩm định snapshot độc lập `validateReceiptSnapshot`: kiểm tra định dạng thập phân an toàn của `totalAmount`, các dòng `items` (`unitPrice`, `lineTotal`, `quantity`) và mảng `warnings`. Bác bỏ mọi phản hồi thiếu tiền hoặc dữ liệu snapshot bị sai lệch thay vì tự ý thế số 0.
- **Nâng cấp `OrderReceiptComponent` (Dual-Path & Cashier Own Receipt):**
  - Bổ sung `@Input() readonly isOwnOrder = input<boolean>(false);`
  - Đánh giá khả năng xem/in phiếu:
    `canViewReceipt = computed(() => this.auth.can(ORDER.READ) || (this.auth.can(ORDER.CONFIRM_OWN) && this.isOwnOrder()))`
  - Điều hướng endpoint tự động trong `preview()`:
    + Quản lý có `ORDER_READ`: gọi `api.get(id)`.
    + Thu ngân có `CONFIRM_OWN` trên đơn của mình: gọi `api.getOwnReceipt(id)`.
  - Xử lý mã lỗi chi tiết theo contract backend:
    + HTTP 403: *"Từ chối truy cập (403): Bạn không có quyền lấy phiếu cho đơn hàng này."*
    + HTTP 409: *"Đơn hàng chưa ở trạng thái đã thanh toán tiền mặt (PAID) để in phiếu."*
    + HTTP 404: *"Không tìm thấy dữ liệu phiếu bán hàng cho đơn này từ máy chủ."*
    + HTTP 500 / Timeout: Cho phép thử lại an toàn (*Không thể lấy phiếu từ máy chủ. Kiểm tra quyền truy cập hoặc dữ liệu gốc rồi thử lại.*).
  - Hỗ trợ in 2 khổ giấy tiêu chuẩn: 58mm và 80mm thông qua `ReceiptPrintService`.

#### 2.3. Hoàn thiện luồng POS Bán lẻ End-to-End tại quầy (`OrderCreatePage`)
- **Tích hợp Modal In Phiếu trực tiếp tại quầy:**
  - Nhúng `<app-modal>` và `<app-order-receipt>` ngay trên màn hình POS.
  - Khi đơn hàng đạt trạng thái `PAID` (hoặc `COMPLETED`, `FULFILLED`): nút "In phiếu bán hàng" chuyển sang màu xanh ngọc (Emerald), kích hoạt click mở modal in phiếu.
  - Thu ngân có thể chọn khổ giấy (58mm / 80mm), xem trước phiếu snapshot và bấm "Mở hộp thoại in / In lại" mà không cần rời khỏi quầy POS.
- **Tạo giao dịch mới (`newSale()`):**
  - Khi đơn hàng đã kết thúc thanh toán, thu ngân bấm "Giao dịch mới": giải phóng `pos.attempt`, xóa sạch giỏ hàng, đặt lại trạng thái và sẵn sàng nhận khách tiếp theo.
- **Tạm giữ & Khôi phục đơn (Park & Resume Orders):**
  - Thu ngân có thể bấm "Tạm giữ & Tiếp tục" để lưu đơn đang `AWAITING_PAYMENT` vào bộ nhớ phiên, dọn quầy phục vụ khách khác.
  - Khi khách quay lại thanh toán, thu ngân mở danh sách "Đơn chờ thanh toán" và bấm "Nạp lại":
    + Nếu có `ORDER_READ`: đối soát qua `getOrder(id)`.
    + Nếu chỉ có `ORDER_PAYMENT_CONFIRM_OWN` trên đơn của mình: đối soát qua `getOwnPaymentStatus(id)`, khôi phục giỏ hàng an toàn và tiếp tục xác nhận thu tiền mặt.

---

### 3. Bảng đối chiếu quyền & Định tuyến Dual-Path

| Vai trò người dùng | Quyền hạn có hiệu lực | Đọc trạng thái đơn (`refreshOrder`) | In phiếu bán hàng (`preview` / `print`) | Vào xem chi tiết (`order-detail`) |
|---|---|---|---|---|
| **Quản lý / Chủ cửa hàng** | `ORDER_READ` (Store-wide) | Gọi `GET /orders/{id}` | Gọi `GET /orders/{id}/receipt` | Cho phép (hiển thị đầy đủ thông tin đơn) |
| **Thu ngân (đơn của chính mình)** | `ORDER_PAYMENT_CONFIRM_OWN` + `cashierKeycloakUserId` khớp | Gọi `GET /orders/{id}/own-payment-status` | Gọi `GET /orders/{id}/own-receipt` (khi `PAID` + `CASH`) | Chặn điều hướng; xem & in trực tiếp qua Modal tại quầy POS |
| **Thu ngân (đơn nhân viên khác)** | `ORDER_PAYMENT_CONFIRM_OWN` | Bị từ chối (403) | Bị từ chối (403) | Bị từ chối (403) |
| **Thu ngân chưa cấp quyền** | Không có quyền xác nhận | Bị từ chối (hiển thị banner chờ Quản lý duyệt) | Bị khóa nút (cần quyền hoặc đơn chưa thanh toán) | Bị từ chối (403) |

---

### 4. Kết quả kiểm chứng thực tế

#### 4.1. Kiểm thử đơn vị (Unit Tests)
- Lệnh thực thi: `npm test -- --watch=false`
- Kết quả: **40/40 test files PASS (100%), 248/248 tests PASS (100%)**, 0 fail, 0 error.
- Các bộ test mới bổ sung:
  1. `order.service.spec.ts` (3 tests mới):
     - Kiểm tra gọi đúng endpoint `getOwnPaymentStatus` không qua `data` wrapper.
     - Kiểm tra xử lý lỗi 403 Forbidden khi bị từ chối quyền.
     - Kiểm tra gọi `getOrder` encode URI an toàn.
  2. `order-receipt.service.spec.ts` (4 tests, +2 tests mới):
     - Kiểm tra nạp endpoint `getOwnReceipt` cho thu ngân.
     - Kiểm tra bác bỏ snapshot lỗi/sai lệch tiền tệ.
  3. `order-receipt.component.spec.ts` (11 tests, +4 tests mới):
     - Thu ngân có `CONFIRM_OWN` xem và in phiếu qua `getOwnReceipt`.
     - Chặn thu ngân xem phiếu khi `isOwnOrder: false`.
     - Xử lý lỗi 409 khi đơn chưa `PAID` bằng tiền mặt.
     - Xử lý lỗi 403 khi backend từ chối truy cập.
  4. `order-create.page.spec.ts` (26 tests, +7 tests mới):
     - `refreshOrder`: gọi `getOwnPaymentStatus` khi thu ngân có `CONFIRM_OWN` trên đơn của mình.
     - `refreshOrder`: dual-path quản lý có `ORDER_READ` tiếp tục gọi `getOrder`.
     - `refreshOrder`: giữ nguyên trạng thái khi backend trả `AWAITING_PAYMENT` (không trừ tiền lần 2).
     - `refreshOrder`: hiển thị lỗi khi `getOwnPaymentStatus` trả 403.
     - `canPrintReceipt` và modal in phiếu: mở đúng khi đơn `PAID` + `CASH`.
     - `newSale`: giải phóng quầy POS khi đơn đã hoàn tất.
     - `resumeParkedOrder`: đối soát qua `getOwnPaymentStatus` cho thu ngân không có `ORDER_READ`.

#### 4.2. Kiểm thử biên dịch Production (`npm run build`)
- Lệnh thực thi: `npm run build`
- Kết quả: **Application bundle generation complete! Exit code 0**, 0 lỗi biên dịch TypeScript, 0 lỗi cú pháp template.

#### 4.3. Kiểm tra tuân thủ Zero Em-Dash
- Chạy script kiểm tra mã ký tự Unicode `\u2014` (`check_emdash.py`) trên toàn bộ 11 file liên quan trong Wave 1.0B.
- Kết quả: **0 violations found!** 100% tuân thủ quy tắc cấm dấu gạch ngang dài.

---

### 5. Danh mục file đã sửa đổi & Tạo mới

| Đường dẫn file | Thao tác | Mô tả trách nhiệm |
|---|---|---|
| `src/app/shared/interfaces/order.interface.ts` | Sửa đổi | Bổ sung interface `OwnOrderPaymentStatusResponse` theo backend DTO contract |
| `src/app/core/services/orders/order.service.ts` | Sửa đổi | Bổ sung phương thức `getOwnPaymentStatus(orderId)` |
| `src/app/core/services/orders/order.service.spec.ts` | Tạo mới | Unit tests cho `OrderService.getOwnPaymentStatus` và error handling |
| `src/app/core/services/orders/order-receipt.service.ts` | Sửa đổi | Tách helper kiểm tra snapshot, bổ sung `getOwnReceipt(orderId)` |
| `src/app/core/services/orders/order-receipt.service.spec.ts` | Sửa đổi | Bổ sung unit tests cho `getOwnReceipt` và snapshot validation |
| `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.ts` | Sửa đổi | Hỗ trợ input `isOwnOrder`, dual-path routing `get` vs `getOwnReceipt`, xử lý mã lỗi 403, 409, 404, 500 |
| `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.html` | Sửa đổi | Cập nhật điều kiện kích hoạt nút in, thông điệp trạng thái và nhãn WCAG |
| `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.spec.ts` | Sửa đổi | Bổ sung 4 unit tests kiểm tra dual-path và error states |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts` | Sửa đổi | Dual-path routing trong `refreshOrder()`, `resumeParkedOrder()`, tích hợp modal in phiếu và new sale |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.html` | Sửa đổi | Bổ sung nút "In phiếu bán hàng", modal in phiếu `<app-order-receipt>`, bảo vệ nút "Chi tiết đơn" |
| `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.spec.ts` | Sửa đổi | Bổ sung 7 unit tests kiểm tra toàn bộ luồng POS Wave 1.0B |
| `WAVE_1_0B_FRONTEND_REPORT.md` | Tạo mới | Báo cáo tích hợp Frontend Wave 1.0B tại root và thư mục nhiệm vụ |

---

### 6. Kết luận & Sẵn sàng bàn giao

Giao diện POS Thu ngân PosAdvance đã đạt mức hoàn thiện thực tế:
- Thu ngân có thể độc lập vận hành trọn vẹn chu trình bán hàng tại quầy: Tạo đơn -> Xác nhận thu tiền mặt -> Tự động đối soát trạng thái (ngay cả khi timeout) -> Mở modal xem trước và in phiếu 58mm/80mm -> Mở giao dịch mới.
- Toàn bộ cơ chế bảo mật và phân quyền được bảo vệ chặt chẽ: không role shortcut, không fallback làm suy yếu phân quyền, đối chiếu creator tin cậy từ dữ liệu backend và tôn trọng tuyệt đối ranh giới quyền của Quản lý chi nhánh.
- Frontend đã sẵn sàng 100% để tích hợp runtime với backend candidate của Codex khi được Owner phê duyệt triển khai.
