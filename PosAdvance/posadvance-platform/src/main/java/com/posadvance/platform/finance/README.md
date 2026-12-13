# Finance module

Finance thuộc `posadvance-platform`. Các module khác sử dụng contract trong `api/`; không import `internal/`.

- `api/`: API thanh toán, sự kiện và query contract.
- `internal/controller/`, `service/`, `repository/`, `entity/`: HTTP, nghiệp vụ và persistence thanh toán.
- `internal/management/`: tổng hợp tài chính và đối soát.
- `internal/shift/`: ca tiền, sổ quỹ, cấp tiền và hoàn tiền; `shift/web/` chứa HTTP cấp tiền.
- `internal/listener/`: xử lý sự kiện tài chính; `internal/util/` chứa mã hóa.

Khi sửa thanh toán hoặc webhook, bắt đầu ở controller tương ứng và lần theo service, repository và API liên quan. Với ca tiền, bắt đầu ở `CashShiftController` hoặc `CashFundingController`, sau đó đọc service trong `shift/`. Giữ nguyên authorization, Store isolation, transaction, locking, idempotency và kiểm tra provider; không mặc định sự kiện đồng bộ có bảo đảm durable.
