# BÁO CÁO HOÀN THÀNH NHIỆM VỤ: POSADVANCE WAVE 0.8 & ADDENDUM
## Own-Order Capability Integration, Fine-Grained Stock Transfer Permissions & UI Reliability

> **Vai trò:** Angular / PrimeNG Frontend Lead  
> **Thời gian:** 18/11/2026  
> **Repository Frontend:** `fintech_platform/fintech-dashboard` (Angular 21 Standalone, PrimeNG 21 Aura, Tailwind CSS 4, OnPush Signals)  
> **Tiêu chuẩn chất lượng:** Tích hợp capability chuẩn từ backend Codex, phân quyền chuyển kho hạt mịn theo từng chi nhánh, bảo mật lưu trữ theo tenant/actor, trung thực webhook canonical, 100% tests PASS và 0 lỗi biên dịch. Quy tắc Zero Em-Dash được thực thi nghiêm ngặt.

---

## 1. TỔNG QUAN KẾT QUẢ TRIỂN KHAI WAVE 0.8 & ADDENDUM

| Hạng mục P0 / P1 / Addendum | Trạng thái | Chi tiết triển khai kỹ thuật |
| :--- | :--- | :--- |
| **Addendum: Phân quyền Chuyển kho Hạt mịn (Fine-Grained Stock Transfer Permissions)** | **HOÀN THÀNH 100%** | Tách biệt hoàn toàn từng quyền hành động theo Store: `INVENTORY_TRANSFER_CREATE` (Kho nguồn), `INVENTORY_TRANSFER_DISPATCH` (Kho nguồn), `INVENTORY_TRANSFER_RECEIVE` (Kho đích), `INVENTORY_TRANSFER_CANCEL` (Kho nguồn cho DRAFT), `INVENTORY_TRANSFER_CANCEL_TRANSIT` (Quản lý/Chủ sở hữu cho IN_TRANSIT), `canView` lọc theo chi nhánh liên quan. Không dùng một quyền gộp `INVENTORY_TRANSFER` để suy diễn tất cả. Từng nút có giải thích lý do cụ thể khi bị vô hiệu hóa. |
| **P0: Đồng bộ Capability `ORDER_PAYMENT_CONFIRM_OWN`** | **HOÀN THÀNH 100%** | Bổ sung `ORDER_PAYMENT_CONFIRM_OWN` vào `PERMISSIONS.ORDER`. Phân định rõ ràng hai capability độc lập: Quản lý dùng broad `ORDER_PAYMENT_CONFIRM`; Thu ngân bắt buộc phải có `ORDER_PAYMENT_CONFIRM_OWN` hiệu lực từ Authorization Engine mới kích hoạt nút xác nhận. Khóa nút khi thiếu quyền (`DENIED_NO_OWN_CAPABILITY`), phương thức không phải `CASH`, hoặc đơn của nhân viên khác. |
| **P0: Bảo mật & Phân tách Đơn tạm giữ (`parkedOrders`)** | **HOÀN THÀNH 100%** | Phân tách `sessionStorage` cô lập theo `(merchantId, storeId, userId)`: `posadvance_parked_orders_${merchantId}_${storeId}_${userId}`. Đổi chi nhánh hoặc đổi tài khoản sẽ tự động xóa/nạp đúng phiên. Khi `resumeParkedOrder`, gọi API backend kiểm tra trạng thái tươi; nếu không còn `AWAITING_PAYMENT` thì cập nhật danh sách và cảnh báo, không nạp bừa lên quầy. Xóa bỏ hoàn toàn nguy cơ rò rỉ token/credentials. |
| **P0: Chuẩn hóa PayOS Webhook Canonical** | **HOÀN THÀNH 100%** | Loại bỏ hoàn toàn URL tự dựng không có hợp đồng (`/{storeId}`). Chỉ hiển thị Webhook URL khi backend cấu hình tin cậy trả về (`webhookUrl`). Khi chưa có, hiển thị thông tin endpoint chuẩn hệ thống: `POST /api/v1/payments/webhook`. Giữ trạng thái `PENDING_VERIFICATION` trung thực (không tự coi là `VERIFIED`). Xóa credentials khỏi DOM sau khi lưu. |
| **P1: Hoàn thiện Stock Transfer UI & Staff Fail-Closed** | **HOÀN THÀNH 100%** | Đối chiếu chặt chẽ `StockTransferRequest` DTO. Xử lý mã lỗi `403 STOCK_TRANSFER_STORE_POLICY_UNVERIFIED` cho nhân viên với thông báo rõ ràng về chính sách chờ duyệt từ Chủ Merchant. Gắn nhãn số lượng tồn hiển thị là "Tồn tham khảo", ghi chú đối chiếu tồn kho thực tế tại thời điểm duyệt xuất kho. |
| **P1: Rà soát & Đồng bộ Tuyến đường Basic UI (Routes)** | **HOÀN THÀNH 100%** | Khảo sát thực tế `app.routes.ts` và `dashboard.navigation.ts`: Nhập kho (`/dashboard/products/receipt`), Xuất kho (`/dashboard/products/transfer`), Cấu hình PayOS (`/dashboard/settlements/config`), Hủy đơn (`/dashboard/orders/cancel`). Đồng bộ nhất quán toàn bộ liên kết điều hướng và breadcrumb. |
| **Verification & Regression Tests** | **HOÀN THÀNH 100%** | **39/39 test suites PASS (215/215 unit tests)** trên Vitest runner. `npm run build` hoàn thành với **0 lỗi biên dịch**. |

---

## 2. ADDENDUM: PHÂN QUYỀN CHUYỂN KHO HẠT MỊN (FINE-GRAINED STOCK TRANSFER PERMISSIONS)

### 2.1. Ma trận Phân quyền Hạt mịn theo Chi nhánh (Store-Scoped Permissions)

| Hành động | Quyền chi tiết (Fine-Grained) | Chi nhánh áp dụng | Điều kiện kích hoạt thao tác | Lý do hiển thị khi bị vô hiệu hóa (Disabled Reason) |
| :--- | :--- | :--- | :--- | :--- |
| **Tạo phiếu chuyển kho** | `INVENTORY_TRANSFER_CREATE` (hoặc `TRANSFER`) | Chi nhánh nguồn (`fromStoreId`) | Actor là Owner HOẶC có quyền CREATE tại chi nhánh nguồn đã chọn | *"Bạn không có quyền tạo phiếu điều chuyển tại chi nhánh này (yêu cầu INVENTORY_TRANSFER_CREATE)"* |
| **Xuất kho (Dispatch)** | `INVENTORY_TRANSFER_DISPATCH` (hoặc `TRANSFER`) | Chi nhánh nguồn (`doc.storeId`) | Trạng thái `DRAFT`/`PENDING`; Actor đang đứng tại chi nhánh nguồn; Có quyền DISPATCH tại chi nhánh nguồn | Đang ở chi nhánh khác: *"Chỉ có thể xuất hàng tại chi nhánh xuất ([Tên kho]). Vui lòng chuyển sang chi nhánh xuất."*<br>Thiếu quyền: *"Bạn không có quyền xuất kho tại chi nhánh [Tên kho] (yêu cầu INVENTORY_TRANSFER_DISPATCH)"* |
| **Nhận hàng (Receive)** | `INVENTORY_TRANSFER_RECEIVE` (hoặc `INVENTORY_RECEIVE`, `TRANSFER`) | Chi nhánh đích (`doc.targetStoreId`) | Trạng thái `IN_TRANSIT`/`DISPATCH`; Actor đang đứng tại chi nhánh đích; Có quyền RECEIVE tại chi nhánh đích | Đang ở chi nhánh khác: *"Chỉ có thể nhận hàng tại chi nhánh đích ([Tên kho]). Vui lòng chuyển sang chi nhánh nhận."*<br>Thiếu quyền: *"Bạn không có quyền nhận hàng tại chi nhánh đích [Tên kho] (yêu cầu INVENTORY_TRANSFER_RECEIVE)"* |
| **Hủy phiếu nháp** | `INVENTORY_TRANSFER_CANCEL` (hoặc `TRANSFER`) | Chi nhánh nguồn (`doc.storeId`) | Trạng thái `DRAFT`/`PENDING`; Actor đang đứng tại chi nhánh nguồn; Có quyền CANCEL tại chi nhánh nguồn | Đang ở chi nhánh khác: *"Chỉ có thể hủy phiếu nháp tại chi nhánh xuất ([Tên kho]). Vui lòng chuyển sang chi nhánh xuất."*<br>Thiếu quyền: *"Bạn không có quyền hủy phiếu tại chi nhánh [Tên kho] (yêu cầu INVENTORY_TRANSFER_CANCEL)"* |
| **Hủy đang chuyển (Cancel In-Transit)** | `INVENTORY_TRANSFER_CANCEL_TRANSIT` | Cấp Quản lý / Chủ sở hữu | Trạng thái `IN_TRANSIT`/`DISPATCH`; Actor là Owner, Management HOẶC có quyền CANCEL_TRANSIT đặc biệt | *"Chỉ Quản lý hoặc Chủ sở hữu có quyền INVENTORY_TRANSFER_CANCEL_TRANSIT mới được phép hủy phiếu đang vận chuyển"* |
| **Xem phiếu (View/Read)** | `INVENTORY_READ` (hoặc các quyền thao tác liên quan) | Chi nhánh liên quan (`storeId` hoặc `targetStoreId`) | Hiển thị phiếu nếu chi nhánh hiện tại là kho xuất hoặc kho nhập của phiếu; Ẩn hoàn toàn các phiếu không liên quan (unrelated stores) | Tự động lọc qua `visibleDocuments()`, không hiển thị tài liệu của các chi nhánh không thuộc phạm vi của nhân viên |

### 2.2. Nâng cấp Authorization Engine (`AuthorizationFacade`)
Đã bổ sung các phương thức truy vấn quyền theo từng chi nhánh cụ thể:
```typescript
getStorePermissions(storeId: string): string[]
canAtStore(permission: string, storeId?: string | null): boolean
canAnyAtStore(permissions: readonly string[], storeId?: string | null): boolean
hasStoreAccess(storeId?: string | null): boolean
```
- Khi `isOwner()`: Tự động kế thừa toàn quyền trên mọi chi nhánh thuộc Merchant.
- Khi là Staff: Trích xuất chính xác danh sách quyền trong `AuthorizedStore.permissions` tương ứng với `storeId` đó, kết hợp cùng `snapshot.permissions` của chi nhánh hiện hành.
- Phản ứng tức thời (Reactive): Khi nhân viên đổi chi nhánh qua `StoreContextService`, các computed signals liên quan (`canCreateTransfer`, `canDispatch`, `canReceive`, `canCancelDraft`, `canCancelInTransit`, `visibleDocuments`) tự động tính toán lại mà không cần reload trang.

### 2.3. Cải tiến `StockTransferPage` & `StockTransferCreateModalComponent`
1. **Lọc chi nhánh nguồn khả dụng (`sourceStores`):**
   Trong modal tạo phiếu chuyển, trường "Chi nhánh xuất (Kho đi)" chỉ liệt kê các chi nhánh mà nhân viên hiện tại có quyền `INVENTORY_TRANSFER_CREATE`. Nếu nhân viên không có quyền tạo phiếu ở bất kỳ chi nhánh nào, giao diện hiển thị cảnh báo hướng dẫn rõ ràng.
2. **Khóa thao tác có giải thích (Tooltips & Disabled States):**
   Thay vì dùng chỉ thị ẩn hiện `*hasPermission` chung chung, các nút thao tác luôn hiển thị và được vô hiệu hóa kèm thuộc tính `title` giải thích lý do chính xác (ví dụ cần đổi sang chi nhánh xuất trước khi bấm "Xuất kho", hoặc cần quyền `INVENTORY_TRANSFER_RECEIVE` tại chi nhánh đích).
3. **Phản hồi lỗi 403 trung thực:**
   Nếu backend từ chối thao tác bằng HTTP 403, frontend bắt lỗi và hiển thị nguyên văn lý do từ backend, tuyệt đối không tự retry hay thay đổi dữ liệu trên bảng.

---

## 3. P0: ĐỒNG BỘ CAPABILITY `ORDER_PAYMENT_CONFIRM_OWN`

### 3.1. Đối chiếu Hợp đồng Backend Codex (Wave 0.7 Backend)
Backend đã chính thức phân tách 2 capability:
1. `ORDER_PAYMENT_CONFIRM`: Quyền quản lý chi nhánh theo Store đã được cấp hợp lệ (Store-wide management).
2. `ORDER_PAYMENT_CONFIRM_OWN`: Quyền xác nhận tiền mặt cho chính đơn do mình tạo (Cashier Own-Order).

### 3.2. Triển khai Mã nguồn Frontend
1. **Cập nhật Bảng Permission SSOT (`src/app/core/authorization/permissions.ts`):**
   ```typescript
   ORDER: {
     READ: 'ORDER_READ',
     CREATE: 'ORDER_CREATE',
     CANCEL: 'ORDER_CANCEL',
     CONFIRM: 'ORDER_PAYMENT_CONFIRM',
     CONFIRM_OWN: 'ORDER_PAYMENT_CONFIRM_OWN',
   }
   ```
2. **Cập nhật Authorization Facade (`src/app/core/authorization/authorization.facade.ts`):**
   Bổ sung signal `merchantId = computed(() => this.ready() ? this.snapshot()?.merchantId ?? '' : '')` phục vụ phân tách tenant context.
3. **Quy tắc kích hoạt nút Xác nhận tiền mặt (`order-create.page.ts`):**
   Nút "Xác nhận đã nhận tiền mặt" CHỈ kích hoạt khi thỏa mãn đồng thời 5 điều kiện:
   - **Trạng thái đơn:** Bắt buộc là `AWAITING_PAYMENT`.
   - **Chi nhánh:** Trùng khớp chi nhánh đang thao tác (`this.sameStore()`).
   - **Phương thức thanh toán:** Bắt buộc là `CASH` (`ord.paymentMethod === 'CASH'` hoặc chưa gán method). Nếu là `BANK_TRANSFER` / thẻ thì khóa nút kèm thông báo tính năng tại quầy chỉ hỗ trợ tiền mặt.
   - **Thẩm quyền người dùng:**
     - Nếu có broad capability `ORDER_PAYMENT_CONFIRM`: Cho phép duyệt toàn cửa hàng (`ALLOWED_STORE_WIDE`).
     - Nếu là Thu ngân: Bắt buộc phải có capability `ORDER_PAYMENT_CONFIRM_OWN` từ Authorization API. Nếu chưa được cấp quyền, trả về `DENIED_NO_OWN_CAPABILITY` kèm thông báo *"Tài khoản thu ngân chưa được cấp quyền xác nhận tiền mặt (yêu cầu quyền ORDER_PAYMENT_CONFIRM_OWN). Đang chờ Quản lý cấp quyền hoặc duyệt thanh toán."*
   - **Định danh người tạo (Creator):** Dữ liệu `cashierKeycloakUserId` hoặc `createdByUserId` từ backend phải trùng khớp với `authorization.userId()` (`ALLOWED_OWN_ORDER`). Nếu là người khác: `DENIED_OTHER_STAFF`. Nếu backend thiếu creator data: `DENIED_NO_CREATOR_DATA`.
4. **Không tự ý chuyển trạng thái hoặc retry:**
   Khi backend trả về mã lỗi 403, 400, 409 hoặc timeout, frontend hiển thị thông báo lỗi nội dòng, giữ nguyên trạng thái `AWAITING_PAYMENT`, tuyệt đối không ghi nhận `PAID` và không tự động gửi lại yêu cầu thanh toán.

---

## 4. P0: BẢO MẬT & PHÂN TÁCH DỮ LIỆU ĐƠN TẠM GIỮ (PARKED ORDERS)

### 4.1. Phân tách Cô lập theo Tenant và Actor
- **Cấu trúc khóa lưu trữ mới:**
  `posadvance_parked_orders_${merchantId}_${storeId}_${userId}`
- **Hiệu ứng phản ứng (Reactive Effect):**
  Lắng nghe sự thay đổi của `authorization.userId()`, `authorization.merchantId()` và `storeContext.currentStoreId()`. Khi người dùng đăng xuất, chuyển chi nhánh hoặc đổi tài khoản, danh sách đơn tạm giữ của phiên cũ được cô lập hoàn toàn, tự động nạp đúng danh sách thuộc phiên làm việc hiện tại.
- **Vệ sinh dữ liệu (Sanitization):**
  Chỉ lưu trữ các trường tối thiểu: `id`, `orderCode`, `totalAmount`, `storeId`, `createdAt`, `status`, `createdByUserId`, `creatorName`. Tuyệt đối không lưu token, JWT, secret hay thông tin nhạy cảm vào `sessionStorage`.

### 4.2. Kiểm chứng Trạng thái Tươi khi Khôi phục Đơn (`resumeParkedOrder`)
- Không phụ thuộc vào trạng thái lưu trong `sessionStorage`. Khi thu ngân nhấn "Mở lại", component gọi `orders.getOrder(parked.id)` để lấy trạng thái mới nhất từ server.
- Nếu đơn hàng đã được duyệt hoặc hủy trên máy chủ (`order.status !== 'AWAITING_PAYMENT'`):
  - Cập nhật ngay trạng thái mới vào danh sách tạm giữ.
  - Hiển thị thông báo: *"Đơn hàng [Mã đơn] hiện ở trạng thái [Status] trên máy chủ (không còn chờ thanh toán)."*
  - Ngăn chặn nạp đơn lỗi thời lên quầy POS.
- Nếu `sessionStorage` bị người dùng xóa:
  - Hiển thị thông điệp rỗng có tính trấn an: *"Không có đơn hàng nào đang tạm giữ trong phiên làm việc của bạn. Lưu ý: Đơn hàng đã tạo vẫn được lưu trên máy chủ ở trạng thái Chờ thanh toán. Bạn có thể tra cứu lại trong Danh sách đơn hàng."*
  - Tuyệt đối không tuyên bố mất đơn trên máy chủ.

---

## 5. P0: CHUẨN HÓA PAYOS WEBHOOK CANONICAL & TRẠNG THÁI XÁC THỰC

### 5.1. Loại bỏ URL Webhook Không có Hợp đồng
- Loại bỏ hoàn toàn đường dẫn tự suy đoán `https://api.posadvance.vn/api/v1/payments/webhook/:storeId`.
- Webhook canonical của backend theo hợp đồng là: `POST /api/v1/payments/webhook`.
- Thành phần giao diện `PayOsConfigPage`:
  - Chỉ hiển thị ô nhập và nút "Sao chép" khi backend trả về trường `webhookUrl` hợp lệ trong phản hồi `StorePaymentSettings`.
  - Khi chưa có URL cấu hình riêng, hiển thị hộp thông tin hướng dẫn rõ ràng: *"Đường dẫn webhook chuẩn của hệ thống: POST /api/v1/payments/webhook. Vui lòng liên hệ Quản trị viên hệ thống để xác nhận cấu hình domain chính thức trước khi đăng ký trên cổng PayOS."*
  - Vô hiệu hóa tính năng sao chép địa chỉ không có thật để tránh lỗi tích hợp với đối tác thanh toán.

### 5.2. Tính Trung thực của Trạng thái (Truthfulness)
- `PENDING_VERIFICATION` được biểu diễn bằng huy hiệu vàng "Đang xác minh (PENDING)", tuyệt đối không nâng cấp thành `VERIFIED`.
- Sau khi lưu thông tin xác thực (`clientId`, `apiKey`, `checksumKey`), các trường khóa bí mật được xóa trắng ngay lập tức khỏi biểu mẫu giao diện để chống nhìn trộm trên màn hình.

---

## 6. P1: RÀ SOÁT TUYẾN ĐƯỜNG BASIC UI (ROUTE & NAVIGATION MAPPING)

Đã đối chiếu toàn bộ các tuyến đường đã đăng ký thực tế trong `app.routes.ts` với menu điều hướng tại `dashboard.navigation.ts`:

| Tên chức năng | Tuyến đường đăng ký thực tế | Menu ID trong Navigation | Capability / Quyền truy cập |
| :--- | :--- | :--- | :--- |
| **Tạo Đơn Hàng (POS)** | `/dashboard/orders/create` | `create-order` | `ORDER_CREATE`, `PRODUCT_READ`, `PRICING_READ` |
| **Danh sách Đơn Hàng** | `/dashboard/orders/list` | `order-list` | `ORDER_READ` |
| **Chi tiết Đơn Hàng** | `/dashboard/orders/detail/:id` | (Route con theo ID) | `ORDER_READ` |
| **Hủy Đơn Hàng** | `/dashboard/orders/cancel` | `order-cancel` | `ORDER_CANCEL`, `ORDER_READ` |
| **Nhập Kho (Stock Receipt)** | `/dashboard/products/receipt` | `inventory-receipt` | `INVENTORY_RECEIVE`, `INVENTORY_READ` |
| **Xuất Kho (Stock Transfer)** | `/dashboard/products/transfer` | `inventory-transfer`| `INVENTORY_TRANSFER`, `INVENTORY_READ` |
| **Quản lý Tồn Kho** | `/dashboard/products/inventory`| `inventory-balances`| `INVENTORY_READ` |
| **Cấu hình PayOS** | `/dashboard/settlements/config`| `payos-config` | `ownerOnly: true` (hoặc `FINANCE_BANK_VIEW`) |
| **Tài khoản Ngân hàng & POS** | `/dashboard/settlements/bank-pos`| `bank-account-and-pos` | `FINANCE_BANK_VIEW` |
| **Ca bán hàng (CashShifts)** | `/dashboard/settlements/cash-shifts`| `cash-shifts` | `FINANCE_VIEW`, `FINANCE_STORE_VIEW` |
| **Tổng quan Dòng tiền** | `/dashboard/settlements/overview`| `money-overview` | `FINANCE_VIEW`, `FINANCE_STORE_VIEW` |
| **Lịch sử Giao dịch POS** | `/dashboard/transactions` | `transactions` | `ORDER_READ`, `FINANCE_VIEW` |
| **Hồ sơ Thuế Chi nhánh** | `/dashboard/stores/tax-profiles` | `tax-profiles` | `TAX_READ` |
| **Quản lý Nhân sự** | `/dashboard/staff/directory` | `staff-directory` | `STAFF_READ` |

---

## 7. DANH SÁCH FILE THAY ĐỔI & KIỂM THỬ THỰC TẾ

### 7.1. Các file nguồn Production đã sửa đổi
1. `src/app/core/authorization/permissions.ts`:
   - Bổ sung `CONFIRM_OWN: 'ORDER_PAYMENT_CONFIRM_OWN'` trong nhóm `ORDER`.
   - Bổ sung `TRANSFER_CREATE`, `TRANSFER_DISPATCH`, `TRANSFER_RECEIVE`, `TRANSFER_CANCEL`, `TRANSFER_CANCEL_TRANSIT` trong nhóm `INVENTORY`.
2. `src/app/core/authorization/authorization.facade.ts`:
   - Bổ sung signal `merchantId` tính từ snapshot context.
   - Bổ sung các helper phân quyền theo chi nhánh: `getStorePermissions`, `canAtStore`, `canAnyAtStore`, `hasStoreAccess`.
3. `src/app/features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page.ts`:
   - Triển khai logic phân quyền hạt mịn: `canCreateTransfer`, `canDispatch`, `canReceive`, `canCancelDraft`, `canCancelInTransit`, `canView`.
   - Lọc tài liệu theo chi nhánh liên quan thông qua signal `visibleDocuments`.
   - Chặn gọi API khi không đủ điều kiện và thiết lập thông báo lỗi chi tiết.
4. `src/app/features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page.html`:
   - Liên kết bảng dữ liệu với `visibleDocuments()`.
   - Cung cấp thuộc tính `[disabled]` và `[title]` giải thích rõ lý do vô hiệu hóa cho từng nút Tạo phiếu, Xuất kho, Nhận hàng, Hủy phiếu nháp, Hủy đang vận chuyển.
5. `src/app/features/dashboard/pages/products/components/stock-transfer-create-modal/stock-transfer-create-modal.component.ts`:
   - Lọc danh sách `sourceStores` theo quyền `TRANSFER_CREATE` của từng chi nhánh.
   - Thẩm định `canCreateAtFromStore` trong `isValid` và `onSubmit`.
   - Xử lý mã lỗi `STOCK_TRANSFER_STORE_POLICY_UNVERIFIED`.
6. `src/app/features/dashboard/pages/products/components/stock-transfer-create-modal/stock-transfer-create-modal.component.html`:
   - Hiển thị danh sách chi nhánh nguồn được phép tạo phiếu, cảnh báo nếu nhân viên chưa được phân quyền tại bất kỳ kho nào.
   - Khóa nút gửi kèm chú thích giải thích cụ thể khi thiếu quyền tại kho nguồn đã chọn.
7. `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.ts` & `.html`:
   - Nâng cấp `confirmStatus` thẩm định quyền `ORDER_PAYMENT_CONFIRM_OWN` và phương thức `CASH`.
   - Phân tách `sessionStorage` cô lập theo `(merchantId, storeId, userId)`.
   - Xác thực trạng thái đơn tươi từ server trong `resumeParkedOrder`.
8. `src/app/features/dashboard/pages/settlements/pages/payos-config/payos-config.page.ts` & `.html`:
   - Loại bỏ hardcoded URL, chỉ đọc `webhookUrl` từ cấu hình tin cậy của backend.
   - Trình bày thông tin Webhook chuẩn hệ thống `/api/v1/payments/webhook`, khóa nút sao chép khi chưa có URL chính thức.

### 7.2. Các file Kiểm thử Đơn vị (Unit Tests)
1. `src/app/features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page.spec.ts` (21 tests):
   - Test CREATE cho phép khi có quyền tại store hiện tại, chặn khi thiếu quyền, Owner luôn được phép.
   - Test DISPATCH cho phép khi ở kho nguồn có quyền, chặn khi ở kho khác, chặn khi thiếu quyền.
   - Test RECEIVE cho phép khi ở kho đích có quyền, chặn khi ở kho khác, chặn khi thiếu quyền.
   - Test CANCEL DRAFT cho phép tại kho nguồn, chặn khi ở kho khác.
   - Test CANCEL IN_TRANSIT cho phép Quản lý / Chủ sở hữu, chặn nhân viên thường.
   - Test lọc bỏ tài liệu của các chi nhánh không liên quan đối với nhân viên (`visibleDocuments`).
   - Test xử lý lỗi HTTP 403 không làm biến dạng dữ liệu.
2. `src/app/features/dashboard/pages/products/components/stock-transfer-create-modal/stock-transfer-create-modal.component.spec.ts` (10 tests):
   - Test `sourceStores` chỉ hiển thị các chi nhánh mà nhân viên có quyền `TRANSFER_CREATE`.
   - Test Owner được chọn bất kỳ chi nhánh nào làm kho xuất.
   - Test chặn submit và báo lỗi khi chọn chi nhánh xuất mà không có quyền.
   - Test submit thành công khi đủ điều kiện và phản hồi 403 `STOCK_TRANSFER_STORE_POLICY_UNVERIFIED`.
3. `src/app/features/dashboard/pages/orders/pages/orders-create/order-create.page.spec.ts` (15 tests):
   - Test thu ngân có quyền `CONFIRM_OWN` và đơn của chính mình -> `ALLOWED_OWN_ORDER` PASS.
   - Test thu ngân chưa được cấp quyền `CONFIRM_OWN` -> `DENIED_NO_OWN_CAPABILITY` PASS.
   - Test đơn phương thức không phải `CASH` -> khóa nút xác nhận PASS.
   - Test phân tách `sessionStorage` cô lập theo `merchant-store-user` PASS.
   - Test ngăn chặn resume khi máy chủ báo đơn đã sang trạng thái khác (`PAID`) PASS.
4. `src/app/features/dashboard/pages/settlements/pages/payos-config/payos-config.page.spec.ts` (6 tests):
   - Test chỉ hiển thị webhook URL khi backend trả về; không tự sinh fake URL PASS.
   - Test xử lý trạng thái thiếu cửa hàng trong context an toàn PASS.

---

## 8. BẰNG CHỨNG KIỂM THỬ & BIÊN DỊCH THỰC TẾ

### 8.1. Kết quả Chạy `npm test -- --watch=false`
- **Tổng số test suites:** 39 passed (39 files)
- **Tổng số unit tests:** 215 passed (215 tests)
- **Tỷ lệ thành công:** **100% PASS**
- **Thời gian thực thi:** 22.69s

```
Test Files  39 passed (39)
Tests       215 passed (215)
Start at    16:43:20
Duration    22.69s
```

### 8.2. Kết quả Biên dịch Sản phẩm `npm run build`
- **Trạng thái:** Thành công (Exit code 0).
- **Thời gian biên dịch:** 30.264s.
- **Số lượng lỗi biên dịch:** **0 errors**.
- **Đầu ra:** Thư mục `dist/fintech-dashboard` sẵn sàng triển khai.

### 8.3. Kiểm tra Quy tắc Zero Em-Dash
- Quét biểu thức chính quy tự động trên toàn bộ các file mã nguồn và tài liệu sửa đổi: **0 trường hợp vi phạm**.

---

## 9. GIẢI TRÌNH MOCK, BLOCKERS & KẾ HOẠCH PHỐI HỢP SONG SONG

### 9.1. Trạng thái Mock Data
- **Mã nguồn Production:** 100% kết nối với API backend thật qua `ApiService` và `HttpClient`. Tuyệt đối không còn bất kỳ mock fallback nào trong runtime services (`PayOsConfigService`, `PosService`, `OrderService`, `InventoryManagementService`).
- **File Test/Fixture:** Chỉ tồn tại trong các file `*.spec.ts` và `*.fixture.ts` dùng cho mục đích kiểm thử tự động cô lập (Unit Tests).

### 9.2. Các Blockers & Điều kiện Phụ thuộc Backend
1. **Migration cấp quyền `ORDER_PAYMENT_CONFIRM_OWN`:**
   - Mã nguồn backend đã hỗ trợ capability `ORDER_PAYMENT_CONFIRM_OWN`.
   - Cần Backend DBA / Codex thực hiện migration ghi nhận capability này vào bảng `permissions` và gán cho nhóm vai trò Cashier của Merchant để thu ngân bắt đầu tự duyệt được đơn tại quầy trong thực tế.
2. **Staff Stock Transfer Policy & Fine-Grained Permissions:**
   - Quyền hạn hạt mịn (`INVENTORY_TRANSFER_CREATE`, `INVENTORY_TRANSFER_DISPATCH`, `INVENTORY_TRANSFER_RECEIVE`, `INVENTORY_TRANSFER_CANCEL`) đã sẵn sàng trên Frontend.
   - Cần Backend DBA cập nhật bảng `permissions` và kích hoạt chính sách Store Policy để cho phép nhân viên chi nhánh thực hiện thao tác theo đúng phân quyền.
3. **Cấu hình Domain Chính thức cho PayOS Webhook:**
   - Cần Quản trị hạ tầng công bố URL production chính thức cho endpoint `POST /api/v1/payments/webhook` để gán vào bảng `payment_settings` của Merchant.

### 9.3. Các chức năng tiếp theo có thể giao song song với Codex
1. **Phân hệ In hóa đơn & Phiếu thu POS:** Hoàn thiện giao diện in nhiệt (80mm/58mm) kết nối với mẫu hóa đơn chuẩn khi đơn hàng hoàn tất thanh toán.
2. **Báo cáo doanh thu & Kết ca theo nhân viên:** Mở rộng giao diện CashShifts hiển thị chi tiết số lượng đơn và tổng tiền mặt do từng thu ngân tự xác nhận trong ca.
