# BÁO CÁO HOÀN THÀNH NHIỆM VỤ: POSADVANCE WAVE 1.0A
## Angular Fullstack Integration Readiness & Basic POS Completion

> **Vai trò:** Frontend Lead / Angular Integration Engineer  
> **Thời gian:** 18/11/2026  
> **Repository Frontend:** `fintech_platform/fintech-dashboard` (Angular 21 Standalone, PrimeNG 21 Aura, Tailwind CSS 4, OnPush Signals)  
> **Repository Backend:** `PosAdvance` (Codex lane)  
> **Tiêu chuẩn chất lượng:** Khắc phục triệt để lỗ hổng Owner permission shortcut, chuẩn hóa trải nghiệm Own-Order Receipt/Status theo năng lực thực tế của backend, đảm bảo 100% tests PASS và 0 lỗi biên dịch. Quy tắc Zero Em-Dash được tuân thủ nghiêm ngặt.

---

## 1. TỔNG QUAN KẾT QUẢ TRIỂN KHAI WAVE 1.0A

| Hạng mục P0 / P1 | Trạng thái | Chi tiết triển khai kỹ thuật |
| :--- | :--- | :--- |
| **P0: Fix Owner Permission Shortcut** | **HOÀN THÀNH 100%** | Loại bỏ hoàn toàn các nhánh `isOwner()` trả về `true` trực tiếp tại `AuthorizationFacade` (`canAtStore`, `canAnyAtStore`, `hasStoreAccess`, `getStorePermissions`), `StockTransferPage` (tất cả các hàm mutation/view) và `StockTransferCreateModalComponent`. Quyền của Owner bắt buộc phải được đối chiếu từ `snapshot.stores` và effective capabilities do backend trả về. |
| **P0: Own-Order Receipt & Status UX** | **HOÀN THÀNH 100%** | Không cấp `ORDER_READ` toàn Store cho Thu ngân (Cashier). Không dùng `sessionStorage` làm trạng thái thanh toán có thẩm quyền. Khi timeout, giữ nguyên trạng thái `UNKNOWN` và hướng dẫn kiểm tra, không tự động retry payment. Xử lý trung thực phản hồi 403 từ API Receipt, hiển thị thông báo rõ ràng kèm lý do thay vì báo in thành công. |
| **P1: Basic UI Usability & Feature Flags** | **HOÀN THÀNH 100%** | Duy trì luồng POS usable, giỏ hàng, parked orders, chuyển Store. CashShift thể hiện chính xác trạng thái chưa khả dụng (`c.enabled: false`) khi backend feature flag tắt. Hoàn thiện bảng điều chuyển kho theo Store liên quan. |
| **Verification & Regression Tests** | **HOÀN THÀNH 100%** | **39/39 test suites PASS (232/232 unit tests)** trên Vitest runner (+10 unit tests mới bao phủ Owner missing permission, inactive store, foreign store, 403). `npm run build` hoàn thành với **0 lỗi biên dịch**. |

---

## 2. P0: FIX OWNER PERMISSION SHORTCUT

### 2.1. Phân tích Lỗ hổng Shortcut được Codex Wave 0.9 ghi nhận
Tại Wave 0.9, Codex Backend Report ghi nhận:
- `authorization.facade.ts`: `canAtStore`, `canAnyAtStore`, `hasStoreAccess` và `getStorePermissions` có kiểm tra `if (this.isOwner()) return true;` hoặc trả về `merchantPermissions` ngay lập tức trước khi kiểm tra mã quyền hoặc Store access.
- `stock-transfer.page.ts`: Các hàm `canCreateTransfer`, `canDispatch`, `canReceive`, `canCancelDraft`, `canCancelInTransit`, `canView` đều có điều kiện `this.authorization.isOwner() ||`.
- `stock-transfer-create-modal.component.ts`: `sourceStores` và `canCreateAtFromStore` tự động cho phép Owner chọn bất kỳ cửa hàng nào mà không kiểm tra capability `TRANSFER_CREATE` tại cửa hàng đó.

**Hậu quả:** Khi một capability mới (ví dụ: `INVENTORY_TRANSFER_CANCEL_IN_TRANSIT`) chưa được chạy migration Flyway trong cơ sở dữ liệu, hoặc khi một Store đang ở trạng thái INACTIVE / thuộc Merchant khác, giao diện frontend của Owner vẫn hiển thị nút hành động và cho phép bấm, dẫn đến việc nhận lỗi 403 / 500 từ backend.

### 2.2. Giải pháp Triển khai tại `AuthorizationFacade`
Toàn bộ các phương thức kiểm tra quyền theo Store tại `src/app/core/authorization/authorization.facade.ts` đã được tái cấu trúc triệt để theo nguyên tắc Fail-Closed:

```typescript
// 1. Lấy danh sách quyền tại Store: Bắt buộc Store phải thuộc snapshot.stores do backend xác minh
getStorePermissions(storeId: string): string[] {
  if (!this.ready() || !storeId) return [];
  const store = this.snapshot()?.stores.find((s) => s.storeId === storeId);
  if (!store) return []; // Store không tồn tại trong context -> không có quyền nào
  const storePerms = store.permissions ? [...store.permissions] : [];
  if (this.snapshot()?.storeId === storeId && this.snapshot()?.permissions) {
    const currentCodes = this.snapshot()!.permissions.map((p) => p.code);
    return Array.from(new Set([...storePerms, ...currentCodes]));
  }
  return storePerms;
}

// 2. Thẩm định quyền tại Store: Kiểm tra hasStoreAccess và danh sách quyền thực tế
canAtStore(permission: string, storeId?: string | null): boolean {
  if (!this.ready() || !storeId) return false;
  if (!this.hasStoreAccess(storeId)) return false;
  return this.getStorePermissions(storeId).includes(permission);
}

canAnyAtStore(permissions: readonly string[], storeId?: string | null): boolean {
  if (!this.ready() || !storeId) return false;
  if (!this.hasStoreAccess(storeId)) return false;
  const storePerms = this.getStorePermissions(storeId);
  return permissions.some((p) => storePerms.includes(p));
}

// 3. Thẩm định quyền truy cập Store: Bắt buộc Store phải nằm trong danh sách active stores từ backend
hasStoreAccess(storeId?: string | null): boolean {
  if (!this.ready() || !storeId) return false;
  return !!this.snapshot()?.stores.some((s) => s.storeId === storeId);
}
```

### 2.3. Loại bỏ Bypass tại `StockTransferPage` và `StockTransferCreateModalComponent`
- **`canView(doc)`:** Bỏ shortcut Owner. Chỉ hiển thị phiếu nếu actor có quyền `INVENTORY_READ` tại Store nguồn (`doc.storeId`) hoặc Store đích (`doc.targetStoreId`).
- **`canCreateTransfer()`:** Bỏ shortcut Owner. Bắt buộc có capability `INVENTORY_TRANSFER_CREATE` tại Store làm việc hiện tại.
- **`canDispatch(doc)`:** Bỏ shortcut Owner. Bắt buộc có capability `INVENTORY_TRANSFER_DISPATCH` tại Store nguồn (`doc.storeId`).
- **`canReceive(doc)`:** Bỏ shortcut Owner. Bắt buộc có capability `INVENTORY_TRANSFER_RECEIVE` tại Store đích (`doc.targetStoreId`).
- **`canCancelDraft(doc)`:** Bỏ shortcut Owner. Bắt buộc có capability `INVENTORY_TRANSFER_CANCEL_DRAFT` tại Store nguồn (`doc.storeId`).
- **`canCancelInTransit(doc)`:** Bỏ shortcut Owner. Bắt buộc có capability `INVENTORY_TRANSFER_CANCEL_IN_TRANSIT` tại Store nguồn (`doc.storeId`).
- **`StockTransferCreateModalComponent`:** `sourceStores` và `canCreateAtFromStore` loại bỏ nhánh `isOwner()`, chỉ liệt kê các Store có `INVENTORY_TRANSFER_CREATE` hợp lệ.

---

## 3. P0: TRẢI NGHIỆM OWN-ORDER RECEIPT & STATUS UX

### 3.1. Phân quyền và Trạng thái Thanh toán Tin cậy
1. **Không mở `ORDER_READ` toàn Store cho Thu ngân:**
   - Thu ngân chỉ được thao tác xác nhận tiền mặt cho chính đơn do mình tạo qua capability `ORDER_PAYMENT_CONFIRM_OWN`.
   - Thu ngân không được cấp `ORDER_READ` của toàn bộ Store nhằm tuân thủ nguyên tắc Least Privilege.
2. **`sessionStorage` không phải trạng thái thanh toán có thẩm quyền:**
   - `sessionStorage` chỉ đóng vai trò lưu tạm payload idempotency key của lượt checkout đang thực hiện nhằm bảo vệ chống submit lặp (duplicate charge).
   - Trạng thái thanh toán của Order chỉ được chuyển sang `PAID` / `COMPLETED` khi backend trả về response thành công xác thực.
3. **Xử lý Timeout và Lỗi mạng:**
   - Khi request `confirmDirectPayment` bị timeout hoặc gián đoạn mạng, frontend giữ nguyên trạng thái `UNKNOWN`.
   - Tuyệt đối không tự động đánh dấu `PAID`, không tự động đánh dấu `FAILED`, và không tự động retry transaction thanh toán.
   - Hướng dẫn thu ngân nhấn nút "Kiểm tra trạng thái" để đối chiếu dữ liệu với máy chủ.

### 3.2. Trải nghiệm In Phiếu Bán Hàng (`OrderReceiptComponent` & POS Banner)
- **Kiểm soát quyền in phiếu:** Nút in phiếu chỉ gọi endpoint khi actor có quyền `ORDER_READ` tại cửa hàng.
- **Giao diện thân thiện khi thiếu quyền:**
   - Tại quầy POS (`order-create.page.html`): Khi đơn hoàn tất, nếu tài khoản thu ngân chưa có quyền `ORDER_READ`, nút in hiển thị ở trạng thái khóa `In phiếu (Cần quyền ORDER_READ)` kèm tooltip giải thích lý do cụ thể, không làm biến mất nút khiến người dùng hoang mang.
   - Tại component xem trước (`order-receipt.component.html`): Nút `In phiếu / Tải lại bản in` bị vô hiệu hóa nếu thiếu quyền `ORDER_READ`.
- **Xử lý trung thực lỗi 403 Forbidden:**
   - Nếu API `/api/v1/orders/{id}/receipt` trả về HTTP 403, hiển thị thông báo lỗi rõ ràng: `"Từ chối truy cập (403): Tài khoản thiếu quyền ORDER_READ tại cửa hàng này để lấy dữ liệu phiếu."`
   - Tuyệt đối không thông báo "Đã in thành công" khi chưa nhận được dữ liệu từ backend.

---

## 4. P1: ĐÁNH GIÁ TÍNH KHẢ DỤNG CÁC GIAO DIỆN BASIC

| Phân hệ nghiệp vụ | Trạng thái tích hợp Backend | Tính khả dụng thực tế (Usability) | Hạn chế / Điểm lưu ý |
| :--- | :--- | :--- | :--- |
| **POS Checkout & In-flight Order** | API thật (`/api/v1/orders/`, `/confirm-direct-payment`) | **SỬ DỤNG TỐT** | Bán hàng tiền mặt tại quầy, giỏ hàng, lưu tạm đơn chờ (parked orders), chuyển Store mượt mà. |
| **Order History & Detail** | API thật (`/api/v1/orders`, `/api/v1/orders/{id}`) | **SỬ DỤNG TỐT** | Yêu cầu quyền `ORDER_READ` tại Store để xem lịch sử và chi tiết đơn. |
| **Thermal Receipt Preview (58/80mm)** | API thật (`/api/v1/orders/{id}/receipt`) | **SỬ DỤNG TỐT** | Hỗ trợ in qua iframe cô lập cho khổ 58mm và 80mm; yêu cầu `ORDER_READ`. |
| **Stock Transfer** | API thật (`/api/v1/catalog/stock-transfers`, `/stock-management/documents`) | **SỬ DỤNG TỐT** | Kiểm soát 5 capability độc lập cho từng Store: CREATE, DISPATCH, RECEIVE, CANCEL_DRAFT, CANCEL_IN_TRANSIT. |
| **Product / Category / Pricing** | API thật (`/api/v1/product-management/products`, `/category`, `/pricing`) | **SỬ DỤNG TỐT** | Tìm kiếm sản phẩm tại quầy, lọc danh mục theo Store và Merchant scope. |
| **CashShift** | API thật (`/api/v1/cash-shifts/**`) | **HIỂN THỊ CHƯA KHẢ DỤNG** | Backend feature flag `CashShiftProperties.enabled = false`. UI hiển thị chính xác thông báo chờ kích hoạt, không giả lập nút bật. |
| **Sales Report** | API thật (`/api/v1/orders` với bộ lọc ngày/Store) | **SỬ DỤNG TỐT** | Tra cứu doanh số theo chi nhánh; chưa phải báo cáo tài chính đã chốt sổ. |

---

## 5. KẾT QUẢ KIỂM CHỨNG & REGRESSION TESTS

### 5.1. Biên dịch Production Build
```bash
npm run build
# Application bundle generation complete. [24.889 seconds] - 0 errors
# Exit code: 0
```

### 5.2. Kết quả Chạy Unit Tests
```bash
npm test -- --watch=false
# Test Files: 39 passed (39)
# Tests:      232 passed (232)
# Duration:   18.26s
# Exit code:  0
```

### 5.3. Danh sách Unit Tests Mới được bổ sung trong Wave 1.0A
1. `src/app/core/authorization/authorization.spec.ts`:
   - `denies Owner action when specific capability is missing from backend catalog or grants (no isOwner shortcut)`: Xác minh Owner bị từ chối nếu thiếu capability trong catalog.
   - `denies Owner action when store is inactive or not present in authorized stores list`: Xác minh Owner bị từ chối nếu Store không active.
   - `denies Owner action for foreign store belonging to another merchant`: Xác minh chặn truy cập Store ngoại lai.
   - `resets context and sets error message on HTTP 403 response`: Xác minh xử lý lỗi 403 an toàn.
2. `src/app/features/dashboard/pages/products/pages/stock-transfer/stock-transfer.page.spec.ts`:
   - `Chủ sở hữu (Owner) cũng phải tuân thủ quyền TRANSFER_CREATE tại chi nhánh làm việc`: Owner thiếu quyền tạo -> từ chối.
   - `Chủ sở hữu (Owner) chỉ nhìn thấy phiếu tại chi nhánh có quyền INVENTORY_READ`: Lọc phiếu theo Store access.
   - `chặn Owner xuất kho khi thiếu capability INVENTORY_TRANSFER_DISPATCH tại kho xuất`.
   - `chặn Owner nhận hàng khi thiếu capability INVENTORY_TRANSFER_RECEIVE tại kho nhận`.
   - `chặn Owner hủy nháp khi thiếu capability INVENTORY_TRANSFER_CANCEL_DRAFT tại kho xuất`.
   - `chặn Owner hủy đang chuyển khi thiếu capability INVENTORY_TRANSFER_CANCEL_IN_TRANSIT tại kho xuất`.
   - `cho phép Owner thực hiện mọi thao tác khi backend thực sự cấp capability tương ứng`.
3. `src/app/features/dashboard/pages/products/components/stock-transfer-create-modal/stock-transfer-create-modal.component.spec.ts`:
   - `Chủ sở hữu (Owner) cũng phải tuân thủ quyền TRANSFER_CREATE tại kho xuất, không có shortcut`: `sourceStores` chỉ hiển thị cửa hàng được cấp quyền thực tế.
4. `src/app/features/dashboard/pages/orders/components/order-receipt/order-receipt.component.spec.ts`:
   - `displays explicit 403 message when backend denies receipt access`: Báo lỗi 403 chính xác.

---

## 6. DANH SÁCH MÀN HÌNH ĐỂ OWNER THỰC HIỆN UAT

Owner có thể tiến hành kiểm thử thực tế (User Acceptance Testing) trên môi trường phát triển tại các đường dẫn sau:

1. **POS Bán hàng & Xác nhận tiền mặt:**
   - URL: `http://localhost:4200/dashboard/orders/create`
   - Kịch bản kiểm thử:
     - Chọn sản phẩm vào giỏ hàng và tạo đơn tiền mặt.
     - Kiểm tra hiển thị huy hiệu quyền: `Thu ngân: Đơn của tôi` (đối với thu ngân tạo đơn) hoặc `Quản lý: Duyệt toàn cửa hàng` (đối với chủ/quản lý).
     - Bấm nút **Xác nhận đã nhận tiền mặt** -> Order chuyển trạng thái `PAID`.
     - Kiểm tra nút **Tạm giữ & Tiếp tục** (Park Order) -> Đơn được đưa vào danh sách chờ và giải phóng quầy POS cho khách tiếp theo.
2. **Chi tiết Đơn hàng & In Phiếu Bán Hàng:**
   - URL: `http://localhost:4200/dashboard/orders/detail/{orderId}`
   - Kịch bản kiểm thử:
     - Xem thông tin chi tiết đơn hàng, dòng tiền và sản phẩm.
     - Chọn khổ giấy 58mm hoặc 80mm và bấm **Mở hộp thoại in / In lại** -> Kiểm tra hiển thị xem trước phiếu nhiệt.
3. **Danh sách Đơn hàng:**
   - URL: `http://localhost:4200/dashboard/orders/list`
   - Kịch bản kiểm thử: Tra cứu lịch sử đơn hàng theo ngày, cửa hàng và trạng thái.
4. **Điều chuyển Hàng hóa (Stock Transfer):**
   - URL: `http://localhost:4200/dashboard/products/stock-transfer`
   - Kịch bản kiểm thử:
     - Bấm **Tạo phiếu điều chuyển** -> Kiểm tra chỉ các Store có quyền tạo mới xuất hiện trong danh sách chọn.
     - Chuyển sang Store nguồn để **Xuất kho** -> Phiếu chuyển sang `IN_TRANSIT`.
     - Chuyển sang Store đích để **Nhận hàng** -> Phiếu chuyển sang `RECEIVED`.
5. **Kiểm tra Ca bán hàng (CashShift):**
   - URL: `http://localhost:4200/dashboard/settlements/cash-shifts`
   - Kịch bản kiểm thử: Xác nhận hệ thống hiển thị trạng thái chưa khả dụng do feature flag backend đang tắt, không có lỗi runtime.

---

## 7. CÔNG VIỆC CẦN BACKEND HỖ TRỢ & HƯỚNG TIẾP THEO

1. **Endpoint Own-Order Status & Own-Receipt cho Thu ngân:**
   - Khi Codex triển khai endpoint `GET /api/v1/orders/{id}/own-payment-status` và `GET /api/v1/orders/{id}/own-receipt`, frontend sẽ tích hợp ngay lập tức để thu ngân không cần quyền `ORDER_READ` toàn cửa hàng mà vẫn tra cứu và in phiếu cho đơn của mình.
2. **Kích hoạt Feature Flag CashShift:**
   - Khi backend sẵn sàng cho migration V5.18/V5.19 và bật `CashShiftProperties.enabled = true`, giao diện quản lý ca và đối soát nhân viên sẽ tự động kích hoạt đầy đủ.
3. **Quản lý Quyền Granular Transfer:**
   - Khi Flyway migration V5_21 được promote vào hệ thống chính, các capability `INVENTORY_TRANSFER_*` sẽ chính thức có hiệu lực trên database, đồng bộ hoàn hảo với giao diện Angular đã hoàn tất.
