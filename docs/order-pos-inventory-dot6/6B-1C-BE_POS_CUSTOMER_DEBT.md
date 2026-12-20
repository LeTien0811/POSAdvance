# 6B-1C-BE — Khách ghi nợ tại quầy (Backend)

> Baseline `muse/order-pos-inventory-dot6` @ `422fd09`. Cổng Backend
> trước Frontend chốt giỏ/thanh toán 6B-1C-FE. Không migration, không
> quyền mới: dùng `POS_OPERATION` tại đúng Điểm Kinh Doanh qua
> `CartAccess`; Chuỗi lấy từ actor đã xác minh, client không gửi mã Chuỗi.

## Contract

### Tra cứu chỉ đọc — `POST /api/v1/pos/customers/lookup`

Body `{storeId, name, phone}`. Trả `200` mọi trạng thái nghiệp vụ:
`{state, customers:[{id, merchantId, name, phone, ambiguousPhone}]}` với
`state` là `EXACT_MATCH`, `PHONE_EXISTS_DIFFERENT_NAME`, `NOT_FOUND`
hoặc `AMBIGUOUS_MATCH` (nhiều khách cũ trùng cả tên + SĐT chuẩn hóa).
Tra cứu tuyệt đối không tạo khách. Tên so khớp sau khi bỏ khoảng
trắng thừa, không phân biệt hoa/thường; SĐT chuẩn hóa `+84`/`84` về `0`.
Thiếu tên/SĐT sai mẫu trả lỗi nghiệp vụ `CUSTOMER_NAME_REQUIRED`,
`CUSTOMER_PHONE_REQUIRED` hoặc `CUSTOMER_PHONE_INVALID`.

### Tạo/gắn khách — `POST /api/v1/pos/customers/resolve-for-debt`

Body `{storeId, name, phone}`, chỉ gọi khi thu ngân bấm
**Tạo & gắn khách để ghi nợ** lúc giỏ chưa chốt. Trả
`{customerId, name, phone, created}`.

- Máy chủ tra lại tại thời điểm ghi: trùng tên + SĐT chuẩn hóa trả
  khách cũ `created=false`; số mới tạo đúng một khách `created=true`.
- Trùng SĐT khác tên chặn `409 POS_CUSTOMER_PHONE_EXISTS_DIFFERENT_NAME`,
  `details.savedName` là tên đã lưu; không tạo khách trùng số, không gắn nợ.
- Nhiều khách trùng cả tên + SĐT chặn `409 CUSTOMER_AMBIGUOUS_MATCH`.
- Khóa `pg_advisory_xact_lock` theo `(merchantId, SĐT chuẩn hóa)` trên
  cùng kết nối/transaction JPA, vì `SELECT FOR UPDATE` không khóa được
  dòng chưa tồn tại. Hai quầy cùng tạo một số mới chỉ tạo một khách.
- Sau khi có `customerId`, Frontend gắn vào giỏ bằng
  `PUT /api/v1/carts/{id}/customer {expectedVersion, customerId}` khi
  giỏ `ACTIVE`/`PREPARED`; bỏ khách gửi `customerId=null` (contract
  hiện hữu đã chấp nhận, không cần bổ sung). Nợ chỉ phát sinh khi
  checkout thành công; tạo khách xong mà checkout lỗi thì khách còn,
  không có nợ.

## Kiểm tra

- `CustomerServiceTest`: bốn trạng thái tra cứu, chuẩn hóa tên/SĐT,
  tra cứu không save, tạo một lần + bấm lại trả khách cũ, trùng SĐT
  khác tên 409 kèm tên đã lưu, mơ hồ bị chặn, khóa advisory đúng khóa.
- `PosCustomerServiceTest`: merchantId chỉ lấy từ actor đã xác minh.
- `CartCustomerAuthorityAdapterTest`: gắn khách đúng Chuỗi qua, khách
  Chuỗi khác/id sai bị chặn. Bean này bổ sung SPI còn thiếu, nếu không
  gắn khách non-null bị chặn 503.
- Gateway không có route Core trong repo (cấu hình runtime ngoài repo);
  UAT qua Gateway xác minh hai POST mới tới Core và CSRF như POST giỏ.
- `CustomerPosDebtLockPgTest`: PostgreSQL thật, khóa advisory cùng
  `(merchantId, SĐT)` chặn giao dịch thứ hai tới khi giao dịch đầu
  kết thúc; cần `POSADVANCE_TEST_PG_URL` riêng, skip không phải PASS.
- Cổng: test chọn lọc khách/POS, `mvn test-compile -fae`, restart Core.
  Không migration nên không có thông báo cập nhật dữ liệu mới.
