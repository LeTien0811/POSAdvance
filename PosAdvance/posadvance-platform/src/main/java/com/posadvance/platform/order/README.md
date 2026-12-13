# Order module

Module Order nằm trong `posadvance-platform` và cung cấp contract cho module khác qua `api/`. Không import package `internal/` từ module khác.

- `api/`: contract, dữ liệu trao đổi và API giỏ hàng.
- `internal/controller/`: HTTP đơn hàng, dashboard, hóa đơn và dữ liệu thuế.
- `internal/service/`: nghiệp vụ đơn hàng; `checkout/`, `calculation/`, `discount/`, `idempotency/`, `snapshot/` và `statemachine/` chứa các phần theo luồng.
- `internal/cart/web/`: HTTP giỏ hàng, gọi contract `CartApi`.
- `internal/cart/`: nghiệp vụ, persistence và chuẩn bị checkout; các class package-private chia sẻ cùng package để giữ phạm vi truy cập nội bộ.
- `internal/salesreturn/`: đổi trả, hoàn tiền và bằng chứng.
- `internal/entity/`, `repository/`, `dto/`, `enums/`, `exception/`: dữ liệu, truy vấn và contract nội bộ.
- `internal/scheduler/`: xử lý tác vụ theo lịch.

Khi chỉnh checkout, bắt đầu tại `OrderController`, lần theo `OrderServiceImpl` và `OrderCheckoutTransactionService`. Khi chỉnh trạng thái, đọc `OrderStateMachine` và `OrderStatus`. Giữ transaction, tenant isolation, idempotency, locking, snapshot, inventory và payment safety. Thứ tự thực tế của từng luồng cần được xác định theo method và call site liên quan.
