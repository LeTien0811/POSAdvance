# BẢNG KIỂM TRA NGHIỆM THU POS BASIC (UAT & RUNTIME SMOKE CHECKLIST)
## PosAdvance Platform - Wave 1.2 Frontend Integration Preparation

- **Phiên bản tài liệu:** Wave 1.2 POS UAT Checklist
- **Ngày lập:** 18/11/2026
- **Trạng thái thực thi:** PLANNED / NOT_RUN (Tất cả 17 kịch bản giữ nguyên trạng thái NOT_RUN cho đến khi môi trường disposable và synthetic data được Owner phê duyệt chính thức).
- **Phạm vi đối chiếu:** RUNTIME_SMOKE_PLAN.md, RUNTIME_SMOKE_CASES.json, WAVE_1_0B_OWN_API_CONTRACT.md, WAVE_1_1_BACKEND_REPORT.md.

---

## 1. ĐIỀU KIỆN TIÊN QUYẾT TRƯỚC KHI THỰC THI RUNTIME

1. **Phê duyệt môi trường Disposable:** Owner duyệt host/port/database cô lập, dữ liệu synthetic rỗng. Không chạy trên môi trường production hoặc DB sandbox dùng chung có dữ liệu thật.
2. **Định danh Actors kiểm thử:**
   - **Cashier A:** Được cấp quyền `ORDER_CREATE` và `ORDER_PAYMENT_CONFIRM_OWN` tại Store A; không được cấp quyền broad `ORDER_PAYMENT_CONFIRM` hay `ORDER_READ`.
   - **Colleague B (Cashier B):** Được cấp quyền `ORDER_CREATE` duy nhất tại Store A (để kiểm thử case N01 và N03 - thiếu quyền xác nhận tiền mặt).
   - **Manager / Setup Operator:** Được cấp quyền `INVENTORY_RECEIPT_CREATE`, `INVENTORY_RECEIPT_POST`, `INVENTORY_READ`, `PRODUCT_CREATE`, `PRICING_MANUAL_SET`, `ORDER_READ`.
3. **Chính sách thanh toán:** Chỉ kiểm thử luồng tiền mặt (CASH). Không gọi provider PayOS/VietQR thật. Feature flag Live Tax Checkout = OFF, CashShift = OFF.
4. **Nguyên tắc ghi nhận kết quả:** Chỉ đánh dấu PASS khi có bằng chứng thực tế từ giao diện UI -> Gateway -> Core API -> PostgreSQL Database. Không dùng mock/stub tại runtime để giả mạo kết quả PASS.

---

## 2. BẢNG MA TRẬN 17 KỊCH BẢN KIỂM THỬ (8 HAPPY PATH + 9 NEGATIVE CASES)

### A. Kịch bản luồng chuẩn (Happy Path: S01 - S08)

| Mã Case | Tên kịch bản | Route / Thao tác UI | Actor & Quyền yêu cầu | Request & Response kỳ vọng | Xử lý trạng thái UI | Bằng chứng Backend cần kiểm tra | Trạng thái | Bằng chứng File |
|---|---|---|---|---|---|---|---|---|
| **S01** | Đăng nhập & Ngữ cảnh phân quyền | `/login` -> Chọn Merchant -> Chọn Store A -> Dashboard Navbar | Cashier A (Token Keycloak hợp lệ) | Request: `GET /api/v1/authorization/context?storeId=A`<br>Response: HTTP 200, DTO chứa subject, storeId=A, permissions: `ORDER_CREATE`, `ORDER_PAYMENT_CONFIRM_OWN` | Skeleton loading khi nạp context; Navbar hiển thị đúng Tên Merchant và Store A; Sidebar ẩn các mục không có quyền | Kiểm tra session tại BFF/Gateway, audit log xác thực, không lưu credential trong local storage | **NOT_RUN** | N/A |
| **S02** | Tải sản phẩm & Giá bán niêm yết | `/dashboard/orders/create` (Tab Sản phẩm / Catalog) | Cashier A (`ORDER_CREATE`, `PRODUCT.READ`, `PRICING.READ`) | Request: `GET /api/v1/product-management/products?view=STORE&storeId=A&sellableOnly=true`<br>Response: HTTP 200, danh sách sản phẩm ACTIVE, giá 16.000 VND (scale chuẩn) | Hiển thị card sản phẩm có tên, SKU, giá 16.000 VND; Skeleton loading khi tải trang; Empty state nếu danh mục rỗng | Bảng `catalog_product`, `product_store_price` tại Store A có giá niêm yết 16.000 VND | **NOT_RUN** | N/A |
| **S03** | Nhập kho ban đầu (Opening Receipt) | `/dashboard/products/inventory/receipt` -> Nút "Tạo phiếu nhập" | Setup Operator (`INVENTORY_RECEIPT_CREATE`, `INVENTORY_RECEIPT_POST`) | Request: `POST /api/v1/catalog/stock-receipts` sau đó `POST /{id}/post`<br>Payload: Qty 5, UnitCost 10.000 VND<br>Response: HTTP 200 | Modal tạo phiếu, loading state khi lưu, toast thông báo thành công, bảng danh sách cập nhật phiếu POSTED | `inventory_balance` tăng 5 đơn vị; `inventory_movement` ghi nhận +5 với đúng mã phiếu nhập kho | **NOT_RUN** | N/A |
| **S04** | Tạo đơn hàng tiền mặt (CASH Order) | `/dashboard/orders/create` -> Chọn 2 sản phẩm -> Bấm "Thanh toán" | Cashier A (`ORDER_CREATE`) | Request: `POST /api/v1/orders`<br>Headers: `Idempotency-Key`<br>Payload: `storeId: A`, `paymentMethod: CASH`, `items: [{variantId, qty: 2}]`<br>Response: HTTP 200, DTO Order: status `AWAITING_PAYMENT`, totalAmount 32.000 | Nút thanh toán bị vô hiệu hóa khi submitting; hiển thị khung đối soát đơn hàng với tổng tiền 32.000 VND, trạng thái "Chờ thanh toán" | `orders` tạo 1 bản ghi creator=CashierA, storeId=A; kho giảm từ 5 xuống 3; `inventory_movement` ghi nhận SALE -2; snapshot COGS 10.000/sp | **NOT_RUN** | N/A |
| **S05** | Xác nhận tiền mặt Own-Order | `/dashboard/orders/create` -> Bấm nút "Xác nhận đã thu tiền mặt" | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`, creator=CashierA) | Request: `POST /api/v1/orders/{id}/confirm-direct-payment`<br>Payload: `{"paymentMethod": "CASH"}`<br>Response: HTTP 200, Order DTO có status `PAID` | Nút xác nhận loading -> cập nhật Order status thành PAID; hiển thị nút "In phiếu bán hàng"; dọn giỏ hàng | `orders.status` chuyển thành PAID; `payment` tạo 1 bản ghi CASH SUCCESS 32.000 VND; tồn kho giữ nguyên 3, không sinh thêm movement SALE | **NOT_RUN** | N/A |
| **S06** | Đọc trạng thái thanh toán riêng | `/dashboard/orders/create` -> Bấm "Kiểm tra trạng thái" | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`) | Request: `GET /api/v1/orders/{id}/own-payment-status`<br>Response: HTTP 200 raw DTO: `orderId`, `orderStatus: PAID`, `totalAmount: "32000.00"`, `evidenceSource: PERSISTED_ORDER` | Nút kiểm tra loading; cập nhật huy hiệu trạng thái PAID đồng bộ backend; bảo toàn chuỗi decimal tiền tệ | Không phát sinh thao tác ghi vào Database; phản hồi có header `Cache-Control: no-store` | **NOT_RUN** | N/A |
| **S07** | Xem & In phiếu bán hàng 58/80mm | `/dashboard/orders/create` -> Bấm "In phiếu bán hàng" -> Chọn khổ 58mm/80mm | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`, Order PAID + CASH) | Request: `GET /api/v1/orders/{id}/own-receipt`<br>Response: HTTP 200 raw DTO `OrderReceiptResponse`: snapshot sản phẩm, đơn giá, tổng tiền, warning | Modal hiển thị bản in đúng kích thước lựa chọn; nút mở hộp thoại in trình duyệt kích hoạt iframe ẩn độc lập | Không phát sinh thao tác ghi DB; không tính lại thuế hay reprice sản phẩm; dữ liệu lấy từ snapshot Order | **NOT_RUN** | N/A |
| **S08** | Bán đơn mới (New Sale) | `/dashboard/orders/create` -> Bấm "Giao dịch mới" (hoặc "Đơn mới") | Cashier A | Thao tác cục bộ giao diện: Xóa sạch giỏ hàng hiện tại, xóa liên kết đơn hàng cũ đã hoàn tất, nạp lại catalog | Giỏ hàng về rỗng 0 sản phẩm, tổng tiền 0 VND, form sẵn sàng phục vụ lượt khách mới; đơn cũ được lưu trữ an toàn | Không gọi bất kỳ endpoint tạo Order hay thanh toán nào khi bấm nút New Sale; không sinh dữ liệu rác | **NOT_RUN** | N/A |

---

### B. Kịch bản biên & Xử lý lỗi (Negative Cases: N01 - N09)

| Mã Case | Tên kịch bản | Thao tác UI & Điều kiện kích hoạt | Actor & Trạng thái | Phản hồi kỳ vọng từ Backend | Phản ứng giao diện UI (Error State) | Bằng chứng Backend cần kiểm tra | Trạng thái | Bằng chứng File |
|---|---|---|---|---|---|---|---|---|
| **N01** | Xác nhận đơn của đồng nghiệp | Cashier A cố tình truy cập hoặc gọi xác nhận đơn do Colleague B tạo | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`, creator != CashierA) | HTTP 403 Forbidden (`OWN_ORDER_READ_ACCESS_DENIED` hoặc `ACCESS_DENIED`) | Nút xác nhận bị vô hiệu hóa kèm tooltip: "Đơn hàng được tạo bởi nhân viên khác"; nếu gọi API, hiển thị banner lỗi đỏ 403 rõ ràng | Không tạo payment; trạng thái Order của Colleague B giữ nguyên AWAITING_PAYMENT; không đổi số lượng tồn kho | **NOT_RUN** | N/A |
| **N02** | Thao tác trên Store không được phân công | Actor cố tình chọn Store B (không có membership hoặc không được phân công) | Cashier A (chỉ thuộc Store A) | HTTP 403 Forbidden | Dropdown chi nhánh chặn lựa chọn; nếu gọi API với `storeId=B`, hiển thị thông báo lỗi chi nhánh không hợp lệ | Không lộ thông tin dữ liệu catalog hay đơn hàng của Store B; không sinh log ngoại lệ lộ thông tin nhạy cảm | **NOT_RUN** | N/A |
| **N03** | Thu ngân thiếu quyền OWN | Cashier B (chỉ có quyền `ORDER_CREATE`, không có `ORDER_PAYMENT_CONFIRM_OWN`) tạo đơn và xem nút xác nhận | Colleague B (`ORDER_CREATE` only) | HTTP 403 Forbidden nếu gửi request xác nhận | Nút "Xác nhận đã thu tiền mặt" bị vô hiệu hóa kèm lý do: "Chưa được cấp quyền ORDER_PAYMENT_CONFIRM_OWN. Đang chờ Quản lý duyệt" | Không tạo payment; Order giữ nguyên AWAITING_PAYMENT; phân quyền tách bạch giữa CREATE và CONFIRM | **NOT_RUN** | N/A |
| **N04** | Gửi lặp đơn & Gửi lặp xác nhận (Double-submit) | Bấm liên tiếp nút Tạo đơn hoặc nút Xác nhận tiền mặt | Cashier A | Backend chặn trùng bằng `Idempotency-Key`: Create trả lại Order đã tạo; Confirm lần 2 trả HTTP 400/409 | Nút bấm chuyển sang `disabled` và hiện spinner `submitting=true` ngay từ cú click đầu tiên; không cho phép click đúp | Chỉ có duy nhất 1 Order và 1 Payment được ghi nhận trong DB; không trừ kho 2 lần; không nhân đôi doanh thu | **NOT_RUN** | N/A |
| **N05** | Mất kết nối / Timeout khi xác nhận tiền mặt | Mô phỏng mạng ngắt kết nối hoặc backend xử lý chậm quá 30s khi POST confirm | Cashier A | Client bắt gặp `TimeoutError` hoặc HTTP 504 Gateway Timeout | UI hiển thị banner cảnh báo: "Yêu cầu bị Timeout. Kết quả chưa xác định (UNKNOWN). Không tự động thử lại. Bấm 'Kiểm tra trạng thái'"; không đổi status thành PAID giả | Không tự động phát sinh Payment thứ 2; khi bấm "Kiểm tra trạng thái", GET `own-payment-status` phục hồi trạng thái thực từ DB | **NOT_RUN** | N/A |
| **N06** | Tạo đơn vượt quá tồn kho khả dụng | Chọn số lượng mua (ví dụ: 10 sp) lớn hơn số lượng tồn kho thực tế (3 sp) | Cashier A | HTTP 400 Bad Request (`INSUFFICIENT_STOCK` hoặc tương đương) | UI hiển thị thông báo lỗi: "Không đủ tồn kho khả dụng để tạo đơn hàng"; giỏ hàng giữ nguyên để thu ngân điều chỉnh | Không tạo bản ghi `orders` mới; không sinh `inventory_movement` SALE; tồn kho thực tế giữ nguyên | **NOT_RUN** | N/A |
| **N07** | In phiếu khi đơn chưa hoàn tất thanh toán | Cố gắng xem hoặc in phiếu cho đơn hàng đang ở trạng thái `AWAITING_PAYMENT` | Cashier A (`ORDER_PAYMENT_CONFIRM_OWN`) | HTTP 409 Conflict (`OWN_RECEIPT_REQUIRES_PAID_CASH_ORDER`) | Nút in phiếu bị vô hiệu hóa hoàn toàn; nếu mở trực tiếp, hiển thị thông báo: "Đơn hàng phải ở trạng thái Đã thanh toán tiền mặt (PAID + CASH)" | Tuyệt đối không sinh snapshot phiếu in giả; không cho phép in khi chưa có tiền vào tài khoản/két | **NOT_RUN** | N/A |
| **N08** | Chuyển kho sai quyền chi nhánh | Thao tác Xuất kho tại Store đích hoặc Nhận kho tại Store nguồn; hoặc dùng quyền broad cũ | Staff chuyển kho | HTTP 403 Forbidden | Nút Xuất kho (TRANSFER_DISPATCH) chỉ sáng tại Store nguồn; Nút Nhận kho (TRANSFER_RECEIVE) chỉ sáng tại Store đích; chặn nếu sai vị trí | Không sinh phiếu chuyển kho bất hợp lệ; không thay đổi số lượng tồn kho tại 2 chi nhánh | **NOT_RUN** | N/A |
| **N09** | Hết hạn phiên làm việc (Session Expiry) | Thao tác khi token Keycloak hết hạn hoặc cookie phiên bị thu hồi | Bất kỳ Actor | HTTP 401 Unauthorized (kèm body rỗng hoặc header đăng nhập) | UI xử lý an toàn không lỗi parse JSON, hiển thị thông báo: "Phiên làm việc đã hết hạn. Vui lòng đăng nhập lại" và điều hướng về trang đăng nhập | Không thực hiện bất kỳ thay đổi dữ liệu nào trên backend khi request không có xác thực hợp lệ | **NOT_RUN** | N/A |

---

## 3. TIÊU CHUẨN NGHIỆM THU ĐẠT CHUẨN (PASS CRITERIA)

Một ca kiểm thử chỉ được chuyển từ `NOT_RUN` sang `PASS` khi hội đủ 4 tiêu chí:
1. **Giao diện người dùng (UI):** Hiển thị đầy đủ 4 trạng thái (Loading skeleton, Empty prompt, Error banner kèm nút Retry/Action, Success state). Không có layout vỡ, không có console error chưa được xử lý.
2. **Hợp đồng API:** Request URL, Headers (`Idempotency-Key`, `Cache-Control`), Payload và Response DTO khớp 100% tài liệu `WAVE_1_0B_OWN_API_CONTRACT.md`. Không tự suy diễn `currencyCode` thành VND khi backend trả `null`.
3. **Phân quyền thực tế:** Thu ngân kiểm tra trạng thái và in phiếu qua route riêng (`/own-payment-status`, `/own-receipt`) mà không cần quyền quản lý `ORDER_READ`.
4. **Tính toàn vẹn cơ sở dữ liệu:** Số lượng tồn kho, bản ghi movement, đơn hàng, thanh toán và snapshot hóa đơn được đối soát trực tiếp trong database PostgreSQL của môi trường disposable.
