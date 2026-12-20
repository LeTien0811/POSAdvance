# 6B-1-BE — Gói Backend cho giao diện bán hàng (POS)

> **Trạng thái:** IMPLEMENTED_UNVERIFIED — chuẩn bị local, **chưa push** | nền `muse/order-pos-inventory-dot6` @ `2051125` (6A-7) | tests phía Muse NOT_RUN | migration mới `V5_158`
> **Quyết định áp dụng:** Owner Review báo cáo 6B-0 ngày 2026-12-20 14:02 +07 — gom tồn dư Backend thành 2 gói; gói này là `6B-1-BE` làm trước FE 6B-1a. Gói `6B-2-BE` (chi tiết đơn, tồn hợp nhất, lookup kho) chỉ làm sau 6B-1d, không nằm trong bản này. Route POS mới song song `/dashboard/pos`, ngắt mạch hàng đợi giỏ và chống sai số float là việc FE 6B-1a/1b/1c, đã ghi vào kế hoạch giao diện.

## 1. Bước này làm gì

Bổ sung đúng 4 contract Backend còn thiếu để FE POS mới không phải suy diễn:

1. **Danh mục POS + lọc danh mục ngưng trước phân trang.**
2. **Giỏ hiện hành duy nhất + `remainingSeconds`.**
3. **Tìm khách hiện hữu chỉ đọc cho bán nợ.**
4. **Kiểm tra và cấp `POS_OPERATION` cho vai trò thu ngân/quản lý.**

Không sửa POS cũ, không đổi route/menu FE, không chạm checkout thẳng cũ (gỡ ở 6C).

## 2. Danh mục POS

- Endpoint mới: `GET /api/v1/pos/catalog/categories?storeId=` — quyền `POS_OPERATION` tại đúng Điểm Kinh Doanh qua `CartAccess` (WorkingContext + fence + ca), Chuỗi lấy từ actor đã xác minh, client không gửi `merchantId`.
- Trả `[{categoryId, code, name, sortOrder, productCount}]`: chỉ danh mục **ACTIVE** thuộc phạm vi Chuỗi (SYSTEM dùng chung + riêng của Chuỗi) và có ít nhất một sản phẩm ACTIVE được bán + hiển thị POS tại Điểm đó; `productCount` đếm đúng điều kiện đó trong một query gom nhóm.
- `GET /api/v1/pos/catalog` sửa lọc danh mục ngưng **trước phân trang ở tầng query**: tập danh mục ACTIVE lấy qua `CategoryQueryApi.findActiveCatalogCategoriesForMerchant` (module Category sở hữu), sản phẩm gắn danh mục ngoài tập ACTIVE bị loại ngay trong SQL count + trang. `totalElements` không còn đếm thừa, trang không còn ngắn. Lọc theo `categoryId` đã ngưng/không thuộc phạm vi trả trang rỗng `totalElements=0`.
- Sản phẩm không gắn danh mục vẫn hiện lưới như trước. Quét mã sản phẩm thuộc danh mục ngưng vẫn trả `effectiveSellable=false, sellableReason=CATEGORY_INACTIVE` để báo đúng lý do.
- FE 6B-1a dùng endpoint danh mục này cho thanh lọc; không gọi `/api/v1/categories` quản trị, không suy danh mục từ trang hiện tại.

## 3. Giỏ hiện hành và đếm ngược

- Endpoint mới: `GET /api/v1/carts/current?storeId=` — trả `{cart: View|null}`.
- Chọn duy nhất một giỏ của đúng thu ngân tại đúng Điểm: **FROZEN còn hạn trước ACTIVE trước PREPARED**, mới nhất (`updatedAt` giảm dần) trong cùng mức ưu tiên. Giỏ FROZEN đã hết hạn và giỏ quá `expiresAt` không được chọn (job dọn mỗi phút / đọc giỏ sẽ dọn). Không có giỏ đang mở thì `cart=null`, FE tạo giỏ mới bằng `POST /api/v1/carts` như cũ.
- Đọc qua đường `get()` hiện hữu: khóa dòng, fence WorkingContext, quyền `POS_OPERATION`, sở hữu giỏ. Đổi Điểm chỉ đọc giỏ của Điểm mới, **không Unfreeze ngầm** giỏ Điểm cũ.
- `View`, `Frozen`, `Summary` thêm `remainingSeconds` (Summary thêm cả `frozenExpiresAt`): tính từ giờ server tại thời điểm trả response, kẹp `>= 0`, `null` khi không có hạn chốt. FE đếm ngược từ mốc nhận response và đồng bộ lại khi tải giỏ; không lấy `Date.now()` máy trạm so trực tiếp với `frozenExpiresAt`.
- Constructor tương thích cũ giữ nguyên cho caller/test hiện hữu.

## 4. Tìm khách hiện hữu (bán nợ)

- Endpoint mới: `GET /api/v1/pos/customers?storeId=&keyword=&page=&size=` — quyền `POS_OPERATION` tại đúng Điểm qua `CartAccess`; trả `{content:[{id, merchantId, name, phone, ambiguousPhone}], totalElements, page, size}`.
- Tìm theo tên một phần (chuẩn hóa như lookup hiện hữu) hoặc số điện thoại một phần (chỉ lấy chữ số, đầu `+84`/`84` chuyển về `0`); từ khóa rỗng trả trang đầu danh sách khách của Chuỗi; phân trang server-side, `size` tối đa 100.
- **Chỉ đọc tuyệt đối:** không gọi `resolveOrCreate`, không tạo khách, không gộp theo số điện thoại — cùng số khác tên là các dòng riêng để thu ngân chọn đúng người. Tạo/sửa khách vẫn qua API quản trị khách hàng riêng; không mở tạo nhanh khách tại quầy ở Đợt 6B.
- `ambiguousPhone=false` trong kết quả tìm kiếm (danh sách đã hiện mọi dòng trùng số trong trang; cờ này chỉ có nghĩa ở lookup tên + số đầy đủ).

## 5. Quyền `POS_OPERATION` — kết quả kiểm tra seed

Kiểm tra migration/seed thật trên HEAD `2051125`: preset thu ngân/quản lý (`V5_85` `PRESET_CASHIER`/`PRESET_STORE_MANAGER`, `V5_114` `PRESET_SALES_CLERK`) **chưa được gán `POS_OPERATION`** — đúng tồn dư Owner yêu cầu báo trước khi mở FE.

Migration `V5_158__pos_operation_permission_grants.sql` xử lý trong cùng gói:

- Tạo/chuẩn hóa mã `POS_OPERATION`: scope `STORE`, `REDELEGABLE`, `ACTIVE`.
- Cấp + kích hoạt lại cho `PRESET_CASHIER`, `PRESET_STORE_MANAGER`, `GROUP_OWNER`, `V2_MERCHANT_OWNER`.
- Cấp cho vai trò STORE hiện hữu đã có `ORDER_CREATE` kèm xác nhận thanh toán (`ORDER_PAYMENT_CONFIRM_OWN`/`ORDER_PAYMENT_CONFIRM`) — cùng chức năng bán + thu tiền; dòng đã bị thu hồi thủ công không bị kích hoạt lại.
- **Không cấp** cho `PRESET_SALES_CLERK` (chỉ lập đơn, không xác nhận thanh toán — POS mới gồm checkout thu tiền nên cấp sẽ nới quyền ngoài ý định preset) và vai trò chỉ có `ORDER_CREATE`.
- NOTICE khi restart Core: số grant preset (kỳ vọng 2), tổng vai trò STORE có quyền, số vai trò STORE có `ORDER_CREATE` nhưng chưa có `POS_OPERATION` (quản trị cấp tay nếu thật sự cần bán tại quầy).

## 6. Tồn dư giữ nguyên, không giấu

- Cảnh báo hạn mức nợ vẫn `debtLimitWarning=false` (chưa có contract Finance hạn mức/số dư); UI không tự bịa số.
- Đơn kết hợp thu + nợ khi Accounting hiệu lực vẫn fail-closed `SPLIT_SALE_POSTING_NOT_IMPLEMENTED` nếu chưa ghi đè `postSplitSale`.
- Nhiều giỏ đang mở cùng thu ngân/Điểm (dữ liệu lịch sử): endpoint giỏ hiện hành chọn theo ưu tiên trên, các giỏ còn lại vẫn xem/hủy qua danh sách `GET /api/v1/carts` như cũ; không tự hủy giỏ thừa.
- Gói `6B-2-BE` chưa làm: `OrderResponse` payments/khách/VAT/lô/số còn trả, DTO tồn hợp nhất, lookup kho.

## 7. Cổng sau khi Lê duyệt push

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=PosBackendContract6B1BeTest,PosCatalogServiceTest,CartFreeze6A4aTest,CartCheckout6A4bTest test
mvn test-compile -fae
# restart Core: Flyway V5_158 trên DB QA, đọc NOTICE POS_OPERATION
```

UAT tay (API hoặc qua FE khi 6B-1a xong):

1. Thu ngân có `POS_OPERATION` gọi danh mục POS: chỉ danh mục ACTIVE có hàng bán được tại Điểm; sản phẩm thuộc danh mục ngưng không xuất hiện trong catalog và `totalElements` khớp số dòng thật qua các trang.
2. Lọc catalog theo danh mục đã ngưng: trang rỗng, tổng 0.
3. Mở POS/F5 khi đang có giỏ FROZEN: `GET /carts/current` trả đúng giỏ chốt kèm `remainingSeconds` giảm dần; đổi Điểm trả giỏ của Điểm mới, giỏ cũ vẫn FROZEN.
4. Tìm khách theo một phần tên và một phần số điện thoại: ra khách hiện hữu của đúng Chuỗi, không tạo khách mới; khách Chuỗi khác không xuất hiện.
5. Vai trò thu ngân/quản lý Điểm vào được catalog/giỏ; vai trò chỉ lập đơn (`PRESET_SALES_CLERK`) bị chặn POS mới.

Xanh cổng này mới mở FE 6B-1a (route song song `/dashboard/pos`, chưa tráo menu, chưa sửa POS cũ).
