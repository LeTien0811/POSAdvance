# BÁO CÁO HOÀN THÀNH NHIỆM VỤ: POSADVANCE WAVE 0.6
## Frontend Truthfulness, Stock Transfer UI & POS UX Closure

> **Vai trò:** Angular / PrimeNG Frontend Lead  
> **Thời gian:** 18/11/2026  
> **Repository Frontend:** `fintech_platform/fintech-dashboard` (Angular 21 Standalone, PrimeNG 21 Aura, Tailwind CSS 4)  
> **Tôn chỉ:** Tuyệt đối không che giấu lỗi backend bằng mock/fixture ở runtime. Đảm bảo tính trung thực (truthfulness) của giao diện, an toàn tiền tệ và trải nghiệm POS liền mạch.

---

## 1. TỔNG QUAN KẾT QUẢ TRIỂN KHAI WAVE 0.6

| Mục tiêu P0 / P1 | Trạng thái | Chi tiết triển khai |
| :--- | :--- | :--- |
| **P0: PayOS Configuration Truthfulness** | **HOÀN THÀNH 100%** | Loại bỏ hoàn toàn mock fallback `catchError(() => of(MOCK_PAYOS_CONFIG))`. Xử lý trung thực HTTP 403 (thiếu quyền), HTTP 500/timeout (máy chủ không sẵn sàng). Bắt buộc chọn Store, loại bỏ `default-store`. Loại bỏ fake `pingTest()`. Bảo mật khóa API: xóa trường nhạy cảm khỏi DOM sau khi lưu. |
| **P0: Stock Transfer UI & Actions** | **HOÀN THÀNH 100%** | Kết nối trực tiếp `StockTransferController.java` (`POST /api/v1/catalog/stock-transfers`). Xây dựng modal `StockTransferCreateModalComponent` chọn kho xuất, kho nhận (`fromStoreId != toStoreId`), tra cứu sản phẩm kho xuất, tạo mã phiếu `TRF-YYYYMMDD-XXXX`. Bổ sung các action thật: Dispatch (Xuất kho), Receive (Nhận hàng), Cancel (Hủy phiếu) kèm kiểm soát double-click và xử lý lỗi 400, 403, 409. |
| **P1: POS Cashier UX Closure** | **HOÀN THÀNH 100%** | Tách biệt tuyệt đối quyền `ORDER_CREATE`, `ORDER_READ`, `ORDER_PAYMENT_CONFIRM`, `ORDER_CANCEL`. Khi đơn ở trạng thái `AWAITING_PAYMENT` và Thu ngân chưa có quyền confirm: hiển thị banner hướng dẫn amber rõ ràng và nút "Tạm giữ & Tiếp tục" (`parkCurrentOrderAndContinue`). Đơn dở dang được lưu trữ vào bộ nhớ phiên (`parkedOrders`), không bị mất và không bị đánh dấu PAID/CANCELLED giả tạo. Bổ sung modal "Đơn chờ thanh toán (N)" để mở lại (`resume`) hoặc kiểm tra trạng thái bất kỳ lúc nào. |
| **P1: Regression Test & Verification** | **HOÀN THÀNH 100%** | Toàn bộ 39 test suites (185 unit tests) chạy với Vitest đều PASS 100%. `npm run build` hoàn thành với 0 lỗi biên dịch. |

---

## 2. P0: TÁI CẤU TRÚC PAYOS CONFIGURATION UI (TRUTHFULNESS & SECURITY)

### 2.1. Vấn đề phát hiện trước khi sửa
1. `PayOsConfigService.getConfig()` sử dụng `catchError(() => of(MOCK_PAYOS_CONFIG))` khiến mọi lỗi mạng, lỗi máy chủ 500 hoặc lỗi 403 Forbidden bị che giấu thành trạng thái cấu hình mẫu có sẵn.
2. `saveConfig()` sử dụng `const storeId = this.storeContext.currentStoreId() || 'default-store'` tự động fallback về store giả `default-store`.
3. `pingTest()` luôn trả về `{ success: true, message: 'Kết nối API PayOS thành công!' }` mà không có bất kỳ kết nối thực tế nào tới provider PayOS hay backend.
4. Màn hình cấu hình lưu trữ và hiển thị API Key, Checksum Key dạng thô trong form sau khi lưu.

### 2.2. Giải pháp kỹ thuật đã triển khai
1. **Loại bỏ runtime mock fallback:**
   - Khi chưa chọn chi nhánh: Service trả về `throwError(() => new Error('NO_STORE_SELECTED'))`. Giao diện hiển thị banner cảnh báo màu vàng yêu cầu chọn chi nhánh từ thanh điều hướng.
   - Khi backend trả về HTTP 403: Giao diện hiển thị chính xác lỗi phân quyền: `"Bạn không có quyền truy cập cấu hình thanh toán của chi nhánh này (yêu cầu quyền FINANCE_BANK_VIEW)"`. Tuyệt đối không biến thành `UNLINKED` hay nạp mock data.
   - Khi backend gặp sự cố (HTTP 500, timeout): Giao diện báo rõ `"Không thể xác minh cấu hình PayOS từ máy chủ. Vui lòng thử lại sau"`.
2. **Loại bỏ hành vi `pingTest` giả mạo:**
   - Thay thế nút Ping test giả bằng nút `"Làm mới trạng thái"` gọi trực tiếp endpoint `GET /api/v1/finances/payment-settings/{storeID}` để phản ánh đúng thực tế trạng thái từ backend (`VERIFIED`, `PENDING_VERIFICATION`, `UNLINKED`).
3. **Bảo mật thông tin chứng thực (Credentials Security):**
   - Sau khi lưu thành công (`POST /api/v1/admin/payos/{storeID}`), component lập tức xóa trắng trường `apiKey` và `checksumKey` khỏi form để bảo vệ dữ liệu nhạy cảm khỏi rò rỉ trên DOM.
   - Hiển thị thông báo trạng thái liên kết bảo mật kèm thông tin tài khoản ngân hàng thụ hưởng đã che mờ (`bankAccountNumberMasked`).
4. **Đường dẫn Webhook động theo chi nhánh:**
   - Webhook URL được tự động sinh theo chi nhánh đang hoạt động: `https://api.posadvance.vn/api/v1/payments/webhook/:storeId` kèm nút Sao chép tiện lợi.

---

## 3. P0: HOÀN THIỆN STOCK TRANSFER UI & WORKFLOW

### 3.1. Đối chiếu Backend Contract
Backend đã có sẵn controller hoàn chỉnh: `StockTransferController.java` (`/api/v1/catalog/stock-transfers`):
- `POST /api/v1/catalog/stock-transfers`: Tạo phiếu chuyển kho DRAFT (yêu cầu quyền `INVENTORY_TRANSFER`).
  - DTO: `StockTransferRequest` (`fromStoreId`, `toStoreId`, `transferNo`, `notes`, `items: [{ merchantProductId, quantity, notes }]`).
- `POST /api/v1/catalog/stock-transfers/{id}/dispatch`: Xuất kho điều chuyển (trạng thái chuyển từ `DRAFT` sang `IN_TRANSIT`, trừ kho xuất).
- `POST /api/v1/catalog/stock-transfers/{id}/receive`: Nhận hàng tại kho đích (trạng thái chuyển từ `IN_TRANSIT` sang `RECEIVED`, cộng kho nhận).
- `POST /api/v1/catalog/stock-transfers/{id}/cancel`: Hủy phiếu điều chuyển (hoàn lại tồn kho xuất nếu đang `IN_TRANSIT`).
- `GET /api/v1/catalog/stock-transfers`: Lấy danh sách phiếu chuyển phân trang.

### 3.2. Triển khai Giao diện Frontend
1. **Modal Tạo phiếu xuất chuyển kho (`StockTransferCreateModalComponent`):**
   - Vị trí: `src/app/features/dashboard/pages/products/components/stock-transfer-create-modal/`
   - Chọn Kho xuất (`fromStoreId`) và Kho nhận (`toStoreId`). Danh sách kho nhận tự động loại trừ kho xuất (`destinationStores` computed).
   - Tự động sinh mã phiếu mẫu `TRF-YYYYMMDD-XXXX` kèm nút tạo lại mã ngẫu nhiên.
   - Tra cứu danh mục sản phẩm của kho xuất thông qua `getReceiptProducts(fromStoreId, keyword)`.
   - Bảng mặt hàng điều chuyển cho phép chỉnh sửa số lượng trực tiếp hoặc xóa dòng.
   - Khóa gửi lặp (double-click prevention) bằng signal `submitting`.
   - Bắt các mã lỗi cụ thể từ backend:
     - 400: Hiển thị lỗi nghiệp vụ (ví dụ: kho trùng nhau, sản phẩm không hợp lệ).
     - 403: Báo lỗi thiếu quyền `INVENTORY_TRANSFER`.
     - 409: Báo lỗi trùng số phiếu chuyển `"Số phiếu chuyển đã tồn tại, vui lòng đổi số phiếu khác"`.
2. **Bảng quản lý điều chuyển (`StockTransferPage`):**
   - Hiển thị danh sách chứng từ điều chuyển kèm huy hiệu trạng thái:
     - `DRAFT` / `PENDING`: Badge xanh dương, cung cấp nút action `"Xuất kho"` và `"Hủy"`.
     - `IN_TRANSIT` / `DISPATCH`: Badge vàng, cung cấp nút action `"Nhận hàng"` và `"Hủy"`.
     - `RECEIVED`: Badge xanh lá, hoàn tất.
     - `CANCELLED`: Badge đỏ, đã hủy.
   - Các nút thao tác tích hợp cờ chống click liên tiếp `actionSubmittingId` và thông báo kết quả inline rõ ràng.

---

## 4. P1: ĐÓNG KHÂU TRẢI NGHIỆM POS THU NGÂN (POS CASHIER UX CLOSURE)

### 4.1. Phân định quyền hạn POS
Hệ thống tuân thủ nghiêm ngặt 4 capability:
- `ORDER_CREATE`: Quyền tạo đơn hàng mới tại quầy POS.
- `ORDER_READ`: Quyền xem chi tiết đơn hàng và lịch sử đơn.
- `ORDER_PAYMENT_CONFIRM`: Quyền xác nhận đã nhận tiền mặt từ khách và đóng đơn thành PAID.
- `ORDER_CANCEL`: Quyền hủy đơn hàng đang chờ thanh toán.

### 4.2. Xử lý trạng thái AWAITING_PAYMENT khi Thu ngân không có quyền CONFIRM
1. **Vấn đề trước đây:**
   - Thu ngân (vai trò Nhân viên) chỉ có quyền `ORDER_CREATE`. Khi đơn hàng tạo xong ở trạng thái `AWAITING_PAYMENT`, các nút "Xác nhận tiền mặt" và "Hủy đơn" đều bị ẩn vì thiếu quyền.
   - Thu ngân bị mắc kẹt trên màn hình, không thể phục vụ khách tiếp theo do quầy POS bị khóa bởi `attempt`.
2. **Cải tiến đã thực hiện:**
   - **Banner hướng dẫn amber trực quan:** Giải thích rõ tài khoản hiện tại cần quyền `ORDER_PAYMENT_CONFIRM` để xác nhận thanh toán, đề nghị báo Quản lý hoặc Chủ cửa hàng duyệt đơn.
   - **Cơ chế Tạm giữ đơn dở dang (`parkCurrentOrderAndContinue`):**
     - Thu ngân nhấn nút `"Tạm giữ & Tiếp tục"` (hoặc `"Lưu tạm & Tạo giao dịch mới"`).
     - Đơn hàng dở dang được lưu vào danh sách `parkedOrders` trong `sessionStorage` (`id`, `orderCode`, `totalAmount`, `storeId`, `createdAt`, `status`).
     - Giải phóng quầy POS bằng `pos.park()`, làm sạch giỏ hàng để thu ngân lập tức phục vụ khách tiếp theo trong hàng chờ.
     - Tuyệt đối KHÔNG tự động chuyển trạng thái đơn sang PAID hay CANCELLED khi chưa có xác nhận từ backend.
   - **Trung tâm quản lý "Đơn chờ thanh toán (N)":**
     - Đặt nút bấm kèm huy hiệu số lượng trên thanh tiêu đề POS.
     - Mở modal danh sách các đơn đang tạm giữ trong ca làm việc.
     - Thu ngân hoặc Quản lý có thể nhấn `"Mở lại"` (`resumeParkedOrder`) để nạp đơn lên quầy, nhấn `"Kiểm tra trạng thái"` để cập nhật nếu Quản lý đã duyệt ở thiết bị khác, hoặc xóa khỏi danh sách khi đơn đã hoàn tất.

### 4.3. Bảng đề xuất Capability cho Chủ Merchant (Owner Capability Proposals)

Dưới đây là khuyến nghị phân quyền tối ưu cho hoạt động POS tại điểm bán:

| Vai trò người dùng | Capabilities khuyến nghị | Mục đích nghiệp vụ |
| :--- | :--- | :--- |
| **Thu ngân ca đơn (Junior Cashier)** | `ORDER_CREATE`, `ORDER_READ`, `PRODUCT_READ`, `PRICING_READ` | Cho phép quét hàng, tạo đơn và xem mã đơn. Đơn ở trạng thái `AWAITING_PAYMENT` sẽ cần Trưởng ca/Quản lý xác nhận tiền mặt để tránh thất thoát tiền két. |
| **Thu ngân tin cậy / Quản lý quầy (Senior Cashier)** | `ORDER_CREATE`, `ORDER_READ`, `ORDER_PAYMENT_CONFIRM`, `PRODUCT_READ`, `PRICING_READ` | Cho phép thu ngân trực tiếp xác nhận đã thu đủ tiền mặt và kết thúc đơn hàng ngay tại quầy mà không cần chờ duyệt. |
| **Cửa hàng trưởng (Store Manager)** | Toàn bộ quyền Order (`CREATE`, `READ`, `CONFIRM`, `CANCEL`) + `INVENTORY_TRANSFER` + `INVENTORY_RECEIVE` | Toàn quyền xử lý đơn hàng, hủy đơn sai sót, điều chuyển hàng hóa giữa các kho chi nhánh. |
| **Chủ Merchant (Owner)** | Toàn quyền hệ thống + `FINANCE_BANK_MANAGE` + cấu hình PayOS | Quản lý thiết lập tài khoản ngân hàng, khóa bí mật PayOS VietQR và phân quyền nhân sự. |

---

## 5. MA TRẬN TỔNG HỢP ROUTE / API / UI STATUS

| Module | Route Angular | Endpoint Backend thực tế | Trạng thái UI | Tình trạng Mock/Live | Bộ test tự động | Ghi chú & Hành động tiếp theo |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **PayOS Config** | `/dashboard/settlements/payos-config` | `GET /api/v1/finances/payment-settings/{storeID}`<br>`POST /api/v1/admin/payos/{storeID}` | Hoàn thiện, Responsive, Bảo mật khóa | **100% Live API**, không còn mock fallback ở runtime | `payos-config.service.spec.ts`<br>`payos-config.page.spec.ts` (11 tests PASS) | Sẵn sàng kết nối PayOS thật khi Merchant cấu hình. |
| **Stock Transfer** | `/dashboard/products/transfer` | `POST /api/v1/catalog/stock-transfers`<br>`POST /api/v1/catalog/stock-transfers/{id}/dispatch`<br>`POST /api/v1/catalog/stock-transfers/{id}/receive`<br>`POST /api/v1/catalog/stock-transfers/{id}/cancel`<br>`GET /api/v1/stock-management/documents` | Hoàn thiện Modal tạo phiếu & Bảng danh sách | **100% Live API** | `stock-transfer-create-modal.component.spec.ts`<br>`stock-transfer.page.spec.ts` (12 tests PASS) | Hỗ trợ đầy đủ vòng đời DRAFT -> IN_TRANSIT -> RECEIVED / CANCELLED. |
| **Stock Receipt** | `/dashboard/products/receipt` | `POST /api/v1/catalog/stock-receipts`<br>`POST /api/v1/catalog/stock-receipts/{id}/post`<br>`GET /api/v1/stock-management/documents` | Hoàn thiện Modal nhập kho & Bảng danh sách | **100% Live API** | `stock-receipt.page.spec.ts` | Phục vụ nhập tồn kho đầu kỳ và nhập mua hàng. |
| **POS Thu ngân** | `/dashboard/orders/create` | `POST /api/v1/orders/checkout`<br>`POST /api/v1/orders/{id}/confirm-direct-payment`<br>`POST /api/v1/orders/{id}/cancel`<br>`GET /api/v1/product-management/products` | Hoàn thiện Giỏ hàng, Cơ chế Parked Order, Phân quyền an toàn | **100% Live API** | `order-create.page.spec.ts` (11 tests PASS) | Thu ngân không bao giờ bị kẹt; bảo lưu đơn chờ thanh toán trong ca. |
| **Hủy đơn hàng** | `/dashboard/orders/cancel` | `POST /api/v1/orders/{id}/cancel`<br>`GET /api/v1/orders/{id}` | Hoàn thiện tra cứu đơn và biểu mẫu lý do hủy | **100% Live API** | `order-cancel.page.spec.ts` | Kiểm tra trạng thái đơn trước khi hủy, bảo vệ idempotency. |
| **Giao dịch POS** | `/dashboard/transactions` | `GET /api/v1/finances/payments`<br>`GET /api/v1/finances/payments/{id}` | Hoàn thiện Bảng lịch sử thanh toán & Modal chi tiết | **100% Live API** | `main.component.spec.ts` (4 tests PASS) | Lọc theo phương thức CASH, PAYOS và trạng thái giao dịch. |
| **Ca bán hàng** | `/dashboard/settlements/cash-shifts` | `GET /api/v1/finances/cash-shifts/{storeId}`<br>`POST /api/v1/finances/cash-shifts/open`<br>`POST /api/v1/finances/cash-shifts/{id}/close` | Hoàn thiện Bảng ca bán hàng & Đếm tiền mặt | **100% Live API** | `cash-shifts.page.spec.ts` (6 tests PASS) | Khóa ca bán hàng theo ngày kinh doanh của Store. |
| **Cài đặt Merchant** | `/dashboard/settings/merchant` | `GET /api/v1/merchants/profile`<br>`PUT /api/v1/merchants/profile` | Hoàn thiện hồ sơ doanh nghiệp & mã số thuế | **100% Live API** | `merchant-settings.page.spec.ts` | Hỗ trợ cập nhật thông tin pháp nhân và người đại diện. |

---

## 6. BẰNG CHỨNG KIỂM THỬ THỰC TẾ (VERIFICATION EVIDENCE)

### 6.1. Kết quả chạy Unit Tests (`npm test` với Vitest)
```text
Test Files  39 passed (39)
Tests       185 passed (185)
Start at    15:37:06
Duration    23.09s
Exit Code   0 (SUCCESS)
```
- Tất cả 39 tệp spec bao gồm các module cốt lõi: Auth, Navigation, POS Order Create, Order Detail, Transactions, Stock Transfer, Stock Receipt, Cash Shifts, Reconciliation, Tax Profiles, PayOS Config đều đạt 100% PASS.

### 6.2. Kết quả Build Production (`npm run build`)
```text
Application bundle generation complete. [18.839 seconds]
Initial total: 6.35 MB
0 compilation errors.
Exit Code 0 (SUCCESS)
```

---

## 7. KẾT LUẬN & BƯỚC ĐI TIẾP THEO

Wave 0.6 đã giải quyết triệt để các mục tiêu P0 và P1:
1. PayOS Configuration đạt tính trung thực 100%, bảo mật credentials, không dùng mock runtime.
2. Stock Transfer UI kết nối backend thật với đầy đủ luồng tạo phiếu, xuất kho, nhận hàng và hủy phiếu.
3. POS Cashier UX không còn tình trạng thu ngân bị kẹt, có cơ chế tạm giữ đơn dở dang (`parked orders`) để bảo vệ luồng thanh toán tại quầy.

Hệ thống frontend sẵn sàng cho đợt kiểm thử tích hợp toàn diện cùng backend POSADVANCE.
