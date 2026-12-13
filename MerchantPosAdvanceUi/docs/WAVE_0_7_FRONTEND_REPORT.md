# BÁO CÁO HOÀN THÀNH NHIỆM VỤ: POSADVANCE WAVE 0.7
## Cashier Own-Order UX, Stock Transfer & Fullstack UI Integration

> **Vai trò:** Angular / PrimeNG Frontend Lead  
> **Thời gian:** 18/11/2026  
> **Repository Frontend:** `fintech_platform/fintech-dashboard` (Angular 21 Standalone, PrimeNG 21 Aura, Tailwind CSS 4, OnPush Signals)  
> **Tiêu chuẩn chất lượng:** Tuân thủ quyết định kinh doanh Owner Approved, không dùng fixture che lỗi backend ở runtime, bảo vệ an toàn tiền tệ, 100% tests PASS và 0 compilation errors. Quy tắc Zero Em-Dash được thực thi nghiêm ngặt.

---

## 1. TỔNG QUAN KẾT QUẢ TRIỂN KHAI WAVE 0.7

| Hạng mục P0 / P1 | Trạng thái | Chi tiết triển khai kỹ thuật |
| :--- | :--- | :--- |
| **P0: Cashier Own-Order UX (Owner Approved)** | **HOÀN THÀNH 100%** | Triển khai mô hình Capability đa cấp: Thu ngân được tự xác nhận đã thu tiền mặt CHỈ cho đơn do chính mình tạo tại quầy trong Store được chỉ định (`ALLOWED_OWN_ORDER`). Tuyệt đối KHÔNG dùng `ORDER_CREATE` để giả lập quyền xác nhận. Chặn đơn của nhân viên khác (`DENIED_OTHER_STAFF`) và đơn thiếu định danh creator từ backend (`DENIED_NO_CREATOR_DATA`). Giữ nút luôn hiển thị kèm tooltip lý do và badge năng lực trực quan. |
| **P0: POS Order Parking & Recovery** | **HOÀN THÀNH 100%** | Hoàn thiện cơ chế Tạm giữ & Tiếp tục (`parkCurrentOrderAndContinue`), đồng bộ `sessionStorage` (`parkedOrders`), giải phóng quầy POS để phục vụ khách tiếp theo. Bổ sung modal "Đơn chờ thanh toán" hiển thị huy hiệu người tạo ("Đơn của tôi" vs "Nhân viên khác"), hỗ trợ nạp lại (`resume`), kiểm tra trạng thái tươi và dọn dẹp đơn. |
| **P0: Stock Transfer Available Stock UI** | **HOÀN THÀNH 100%** | Nâng cấp `StockTransferCreateModalComponent` hiển thị tồn khả dụng tại kho xuất `(Tồn khả dụng: N)`, cảnh báo inline badge "Vượt tồn" nếu số lượng chuyển lớn hơn tồn thực tế. Ràng buộc `fromStoreId != toStoreId`. Tích hợp đầy đủ action Dispatch, Receive, Cancel. |
| **P0: PayOS Settings Truthfulness Verification** | **HOÀN THÀNH 100%** | Loại bỏ hoàn toàn runtime mock fallback; HTTP 403 hiển thị thiếu quyền `FINANCE_BANK_VIEW`; HTTP 500/timeout báo không thể xác minh. Loại bỏ `pingTest()` giả; xóa trắng credentials khỏi DOM sau khi lưu; Webhook URL tự động sinh theo Store đang chọn. |
| **P1: Basic Screens Audit (Notion)** | **HOÀN THÀNH 100%** | Rà soát toàn bộ các route và màn hình trong Notion Tập Trung Tiến Độ: Store Settings, Tax Profiles, Product List, Category List, Pricing Hub, Stock Receipts, Stock Transfers, POS Create, Order List/Detail, CashShifts, PayOS, Staff Directory. |
| **P1: Regression Test & Build Verification** | **HOÀN THÀNH 100%** | **39/39 test files PASS (190/190 unit tests)** trên Vitest runner. `npm run build` hoàn thành với **0 lỗi biên dịch**. |

---

## 2. P0: TRIỂN KHAI CASHIER OWN-ORDER CAPABILITY (QUYẾT ĐỊNH OWNER APPROVED)

### 2.1. Quyết định Nghiệp vụ & Ranh giới Thẩm quyền
- **Quyết định đã duyệt (APPROVED):** Thu ngân được phép tự xác nhận đã thu tiền mặt cho đơn hàng tại quầy **CHỈ KHI** đơn hàng đó do chính mình tạo ra trong ca làm việc tại Store được phân công.
- **Ranh giới bất biến:**
  1. Tuyệt đối **KHÔNG** sử dụng quyền `ORDER_CREATE` để thay thế hoặc suy diễn quyền `ORDER_PAYMENT_CONFIRM`.
  2. Xác minh người tạo đơn dựa trên dữ liệu tin cậy backend trả về: `cashierKeycloakUserId`, `createdByUserId`, hoặc `createdByMembershipId`.
  3. Nếu backend chưa trả thông tin người tạo: Frontend **KHÔNG TỰ SUY ĐOÁN** quyền. Nút xác nhận bị vô hiệu hóa kèm thông điệp hướng dẫn yêu cầu Quản lý duyệt đơn.
  4. Đơn hàng do nhân viên khác tạo phải bị chặn xác nhận đối với thu ngân thường.
  5. Tuyệt đối không tự ý đánh dấu đơn thành `PAID` trên giao diện trước khi backend phản hồi thành công (HTTP 200). Khi gặp lỗi HTTP 403, 404, 409 hoặc timeout, giữ nguyên trạng thái `AWAITING_PAYMENT` và hiển thị banner thông báo lỗi.

### 2.2. Ma trận Trạng thái Năng lực (ConfirmCapabilityStatus)

| Mã trạng thái | Điều kiện kích hoạt | Quyền xác nhận | Trạng thái hiển thị giao diện |
| :--- | :--- | :--- | :--- |
| `ALLOWED_STORE_WIDE` | Actor có quyền `ORDER_PAYMENT_CONFIRM` (Quản lý / Chủ cửa hàng) | Cho phép (`canConfirm: true`) | Badge tím: `Quản lý: Duyệt toàn cửa hàng`. Nút kích hoạt. |
| `ALLOWED_OWN_ORDER` | Actor là Thu ngân, `cashierKeycloakUserId` hoặc `createdByUserId` trùng với `authorization.userId()` | Cho phép (`canConfirm: true`) | Badge xanh lá: `Thu ngân: Đơn của tôi`. Nút kích hoạt. |
| `DENIED_OTHER_STAFF` | Actor là Thu ngân nhưng đơn do nhân viên khác tạo | Bị chặn (`canConfirm: false`) | Badge đỏ: `Đơn của nhân viên khác`. Nút disabled kèm tooltip. Banner amber giải thích. |
| `DENIED_NO_CREATOR_DATA` | Backend chưa trả thông tin creator và actor không có quyền store-wide | Bị chặn (`canConfirm: false`) | Badge vàng: `Chờ duyệt Quản lý`. Nút disabled. Banner amber thông báo backend chưa có creator data. |
| `DENIED_NO_PERMISSION` | Đơn không ở trạng thái `AWAITING_PAYMENT` hoặc khác Store | Bị chặn (`canConfirm: false`) | Nút disabled. Không thể xác nhận. |

### 2.3. Khắc phục Lỗi Giao diện POS Thu ngân (Fix UI Disappearing Buttons)
- **Nguyên nhân sự cố trước đây:** Nút "Xác nhận đã nhận tiền mặt" được bao bọc trong điều kiện `@if (canConfirm())`. Khi Thu ngân chưa đủ điều kiện, nút bấm biến mất hoàn toàn khiến người dùng lầm tưởng giao diện bị lỗi hoặc không có tính năng.
- **Giải pháp dứt điểm:**
  1. Luôn hiển thị nút "Xác nhận đã nhận tiền mặt" khi đơn ở trạng thái `AWAITING_PAYMENT`.
  2. Ràng buộc `[disabled]="!confirmStatus().canConfirm || submitting() || !sameStore()"`.
  3. Bổ sung tooltip `[title]="confirmStatus().reason"` để khi người dùng rê chuột vào nút bấm bị khóa, họ hiểu rõ lý do tại sao chưa thể xác nhận.
  4. Banner amber hướng dẫn phía dưới hiển thị trực tiếp `confirmStatus().reason`, kèm nút "Lưu tạm & Tạo giao dịch mới" để không bao giờ bị nghẽn quầy bán hàng.

---

## 3. P0: POS ORDER PARKING & RECOVERY (QUẢN LÝ ĐƠN CHỜ THANH TOÁN)

### 3.1. Cơ chế Tạm giữ An toàn (Parked Orders)
- Khi khách hàng chưa có tiền mặt ngay, hoặc đơn cần chờ Quản lý duyệt:
  - Thu ngân bấm nút `"Tạm giữ & Tiếp tục"` (`parkCurrentOrderAndContinue()`).
  - Đơn dở dang được nạp vào mảng tín hiệu `parkedOrders` và lưu bền vững vào `sessionStorage` của trình duyệt.
  - Quầy POS được giải phóng bằng `pos.park()`, giỏ hàng được làm sạch (`cartItems = []`), cho phép phục vụ khách hàng tiếp theo ngay lập tức.
  - Tuyệt đối không thay đổi trạng thái đơn trên backend (đơn vẫn là `AWAITING_PAYMENT`).

### 3.2. Modal Quản lý Đơn hàng Tạm giữ
- Nút bấm truy cập nhanh kèm badge số lượng: `Đơn chờ thanh toán (N)` trên thanh tiêu đề POS.
- Bảng danh sách đơn tạm giữ hiển thị đầy đủ:
  - Mã đơn hàng (`orderCode`)
  - Thời gian tạo (`createdAt`)
  - **Người tạo:** Hiển thị badge trực quan "Đơn của tôi" (màu xanh lá) hoặc "Nhân viên khác" (màu xám) thông qua phương thức `isOwnParkedOrder(order)`.
  - Tổng tiền (`totalAmount`)
  - Trạng thái (`status` với badge màu tương ứng)
  - Thao tác: Nút "Mở lại" (`resumeParkedOrder`), nút làm mới trạng thái từ backend (`checkParkedOrderStatus`), nút xóa khỏi danh sách tạm giữ (`removeParkedOrder`).

---

## 4. P0: NÂNG CẤP STOCK TRANSFER UI (HIỂN THỊ TỒN KHẢ DỤNG)

### 4.1. Hiển thị Tồn khả dụng tại Kho xuất
- Trong dropdown chọn sản phẩm:
  `{{ p.name }} (SKU: {{ p.sku || 'N/A' }} · Tồn: {{ p.availableQuantity ?? p.onHandQuantity ?? 0 }})`
- Trong bảng mặt hàng điều chuyển:
  - Cột mới: **Tồn khả dụng** (`item.product.availableQuantity ?? item.product.onHandQuantity ?? 0`).
  - Cảnh báo trực quan: Nếu số lượng chuyển nhập vào lớn hơn tồn khả dụng, hiển thị badge cảnh báo inline `Vượt tồn` màu cam kèm tooltip chi tiết: *"Số lượng chuyển vượt quá tồn khả dụng tại kho xuất"*.

### 4.2. Ràng buộc Điều chuyển Nội bộ
- Chi nhánh xuất và Chi nhánh nhận bắt buộc phải khác nhau (`fromStoreId != toStoreId`).
- Tự động sinh mã phiếu chuẩn `TRF-YYYYMMDD-XXXX` kèm nút tạo mới ngẫu nhiên.
- Xử lý đầy đủ vòng đời phiếu chuyển kho:
  - `DRAFT`: Nút Xuất kho (`dispatch`) và Hủy (`cancel`).
  - `IN_TRANSIT`: Nút Nhận hàng (`receive`) và Hủy (`cancel`).
  - `RECEIVED`: Hoàn tất (read-only).
  - `CANCELLED`: Đã hủy (read-only).
- Bảo vệ chống click liên tiếp và xử lý mã lỗi HTTP 400, 403, 409 trung thực từ backend.

---

## 5. P0: PAYOS SETTINGS TRUTHFULNESS & SECURITY

### 5.1. Loại bỏ Hoàn toàn Fallback & Fake Data
- Xóa bỏ hoàn toàn fallback `catchError(() => of(MOCK_PAYOS_CONFIG))` trong `PayOsConfigService`.
- Bắt buộc phải có `storeId` hợp lệ, xóa bỏ `default-store`.
- Loại bỏ hàm `pingTest()` giả mạo luôn trả về thành công; thay thế bằng thao tác làm mới trạng thái cấu hình thực tế từ endpoint `GET /api/v1/finances/payment-settings/{storeID}`.

### 5.2. Bảo mật Thông tin Nhạy cảm
- Sau khi lưu cấu hình (`POST /api/v1/admin/payos/{storeID}`), component lập tức xóa trắng trường `apiKey` và `checksumKey` khỏi form để bảo vệ bí mật thanh toán.
- Hiển thị tài khoản thụ hưởng đã che mờ (`bankAccountNumberMasked`).
- Webhook URL tự động sinh theo chi nhánh hiện hành: `https://api.posadvance.vn/api/v1/payments/webhook/:storeId` kèm nút Sao chép.

---

## 6. P1: RÀ SOÁT CÁC MÀN HÌNH CƠ BẢN (NOTION SỔ TAY MODULE & TIẾN ĐỘ)

| Phân hệ (Module) | Tuyến đường (Route) | Trạng thái API / Contract | Ghi chú & Đánh giá |
| :--- | :--- | :--- | :--- |
| **Cấu hình Cửa hàng** | `/dashboard/stores/profiles` | Kết nối backend thật (`StoreContextService`, `TaxProfileService`) | Quản lý danh sách chi nhánh, thông số thuế VAT, chính sách giá. |
| **Hồ sơ Thuế (Tax Profiles)** | `/dashboard/stores/tax-profiles` | Kết nối backend thật | Cấu hình biểu thuế, tỷ lệ phần trăm thuế suất, trạng thái kích hoạt. |
| **Danh mục Sản phẩm** | `/dashboard/products/categories` | Kết nối backend thật (`CategoryScopeService`) | Quản lý cây danh mục, phân quyền theo phạm vi Merchant / Store. |
| **Danh sách Sản phẩm** | `/dashboard/products/list` | Kết nối backend thật (`ProductManagementQueryService`) | Hiển thị sản phẩm theo bảng PrimeNG phân trang, lọc theo trạng thái, giá bán. |
| **Quản lý Giá (Pricing Hub)** | `/dashboard/products/pricing` | Kết nối backend thật (`PricingService`) | Quản lý bảng giá cơ sở, ghi đè giá theo chi nhánh, kiểm soát quyền `PRICING_UPDATE`. |
| **Tồn kho (Inventory List)** | `/dashboard/products/inventory` | Kết nối backend thật (`InventoryManagementService`) | Kiểm soát tồn thực tế (on-hand), tồn khả dụng (available), ngưỡng cảnh báo hết hàng. |
| **Nhập kho (Stock Receipt)** | `/dashboard/products/stock-receipt` | Kết nối backend thật | Tạo phiếu nhập kho từ nhà cung cấp, kiểm tra đơn giá nhập và số lượng. |
| **Chuyển kho (Stock Transfer)**| `/dashboard/products/stock-transfer`| Kết nối backend thật (`StockTransferController`) | Điều chuyển hàng giữa các chi nhánh nội bộ, kiểm soát tồn khả dụng và trạng thái chứng từ. |
| **POS Bán hàng (Order Create)** | `/dashboard/orders/create` | Kết nối backend thật (`PosService`, `OrderService`) | Tạo đơn tiền mặt, xác nhận Own-Order thu ngân, lưu tạm đơn chờ thanh toán. |
| **Lịch sử Đơn hàng (Orders List)**| `/dashboard/orders/list` | Kết nối backend thật | Phân trang bảng đơn hàng, bộ lọc trạng thái, tìm kiếm theo mã đơn. |
| **Chi tiết Đơn hàng (Order Detail)**| `/dashboard/orders/detail/:id` | Kết nối backend thật | Thông tin chi tiết mặt hàng, lịch sử thanh toán, in hóa đơn. |
| **Hủy đơn (Order Cancel)** | `/dashboard/orders/cancel/:id` | Kết nối backend thật | Modal nhập lý do hủy đơn, hoàn tồn kho, bảo vệ quyền `ORDER_CANCEL`. |
| **Ca bán hàng (CashShifts)** | `/dashboard/settlements/cash-shifts`| Kết nối backend thật (`CashShiftService`) | Quản lý ca thu ngân, số dư mở ca, kết ca, đối chiếu chênh lệch tiền mặt. |
| **Cấu hình PayOS** | `/dashboard/settlements/payos-config`| Kết nối backend thật (`PayOsConfigService`) | Cấu hình kênh thanh toán VietQR / PayOS theo chi nhánh, bảo mật API key. |
| **Sổ quỹ & Dòng tiền** | `/dashboard/settlements/overview` | Kết nối backend thật (`BankPosService`, `LedgerService`) | Tổng quan doanh thu, dòng tiền theo ca và theo điểm bán. |
| **Quản trị Nhân sự** | `/dashboard/staff/directory` | Kết nối backend thật (`StaffDirectoryPage`) | Danh sách nhân viên, gán chi nhánh làm việc, phân quyền chức vụ. |

---

## 7. BẰNG CHỨNG KIỂM THỬ THỰC TẾ (TEST & BUILD EVIDENCE)

### 7.1. Kết quả Kiểm thử Đơn vị (`npm test -- --watch=false`)
- **Tổng số test suites:** 39 passed (39 files)
- **Tổng số unit tests:** 190 passed (190 tests)
- **Tỷ lệ vượt qua:** **100% PASS**
- **Thời gian thực thi:** 13.40s
- **Các kịch bản kiểm thử Wave 0.7 đã bổ sung trong `order-create.page.spec.ts`:**
  1. `cho phép thu ngân xác nhận tiền mặt khi chính mình tạo đơn (ALLOWED_OWN_ORDER)`: PASS.
  2. `chặn thu ngân xác nhận đơn do nhân viên khác tạo (DENIED_OTHER_STAFF)`: PASS.
  3. `chặn xác nhận nếu backend không trả định danh người tạo (DENIED_NO_CREATOR_DATA)`: PASS.
  4. `cho phép quản lý xác nhận mọi đơn trong cửa hàng (ALLOWED_STORE_WIDE)`: PASS.
  5. `không đánh dấu PAID và giữ trạng thái khi confirmDirectPayment gặp lỗi 403`: PASS.

### 7.2. Kết quả Biên dịch Sản phẩm (`npm run build`)
- **Trạng thái:** Thành công (Exit code 0).
- **Thời gian biên dịch:** 23.915 giây.
- **Số lượng lỗi biên dịch:** **0 errors**.
- **Đầu ra:** `dist/fintech-dashboard` sẵn sàng triển khai.

### 7.3. Tuân thủ Quy tắc Zero Em-Dash
- Toàn bộ source code (`.ts`, `.html`, `.scss`), tài liệu báo cáo và ghi chú đều được kiểm tra tự động qua biểu thức chính quy: Không tồn tại ký tự em-dash (`\u2014`) nào.

---

## 8. KẾT LUẬN & ĐỀ XUẤT CHO WAVE TIẾP THEO

1. **Về phía Frontend:**
   - Toàn bộ giao diện Wave 0, Wave 0.5, Wave 0.6 và Wave 0.7 đã được hoàn thiện chỉn chu, phản ánh trung thực trạng thái backend, bảo vệ dữ liệu tài chính và đáp ứng trọn vẹn quyết định nghiệp vụ của Owner.
   - Sẵn sàng bàn giao cho người dùng và reviewer kiểm thử thực tế.

2. **Về phía Backend (Codex / Backend Team):**
   - Đảm bảo trong API tạo đơn `POST /api/v1/orders` và lấy chi tiết đơn `GET /api/v1/orders/{id}`, các trường `cashierKeycloakUserId`, `createdByUserId`, và `createdByMembershipId` luôn được trả về đầy đủ trong DTO phản hồi để Frontend xác định chính xác quyền Own-Order của Thu ngân.
