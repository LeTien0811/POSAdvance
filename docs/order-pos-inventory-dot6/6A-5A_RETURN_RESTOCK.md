# 6A-5a — Void/own-manager + trả hàng/hoàn kho đúng đơn vị & lô

Trạng thái: **IMPLEMENTED_UNVERIFIED, chuẩn bị local, CHƯA PUSH**.
Baseline: `muse/order-pos-inventory-dot6` @ `d58cf89`. Migration mới: `V5_152`.
Muse tests: **NOT_RUN** (Lê chạy gate local sau khi duyệt push).
Phần còn lại của 6A-5: **6A-5b** phân bổ hoàn tiền theo `order_payment_allocations`
(tiền mặt/chuyển khoản/nợ, quản lý đổi sang tiền mặt kèm lý do + chứng cứ).

## Phạm vi

1. **Void chỉ cho đơn chưa COMPLETED/chưa chốt tài chính.**
   - `COMPLETED` → `409 ORDER_COMPLETED_REQUIRES_FULL_RETURN` (đi trả hàng đầy đủ + hoàn tiền).
   - `PAID`/đã chốt tài chính → `409 ORDER_PAID_REQUIRES_RETURN_REFUND`.
   - Hủy lại đơn đã `CANCELLED` là idempotent, không bù trừ/giải phóng quota lần hai.
   - Thu ngân chỉ hủy/trả đơn của mình; đơn của người khác cần quyền store-wide
     `ORDER_READ_STORE` (hoặc đọc toàn Chuỗi khi hủy) + lý do bắt buộc + audit
     (`cancelled_by_membership_id/cancelled_at/cancellation_reason`; trả hàng ghi
     `requested_by` + `reason` trên case).
2. **Trả hàng theo đơn vị bán, hoàn kho/COGS theo đơn vị cơ sở.**
   - `requestedQty` là số đơn vị bán gốc (Thùng); snapshot
     `sold_unit_code/conversion_rate/base_unit_code/requested_base_qty/received_base_qty`
     lấy từ `OrderItem`, thiếu/mâu thuẫn chứng cứ → `RETURN_UNIT_SNAPSHOT_MISSING/INCONSISTENT`,
     không suy diễn hệ số.
   - Trần tích lũy cả số bán lẫn số cơ sở qua nhiều lần trả từng phần (scale 4).
   - Multi-lot: kế hoạch phân bổ `return_case_item_lot_allocations` theo thứ tự
     allocation gốc trừ phần đã trả từng lô; client chỉ định `lotId` thì chỉ trả
     vào lô đó và bị chặn theo phần còn lại của lô.
   - Thiếu giá vốn: `unit_cost = NULL`, `cost_evidence_status = MISSING_COST_EVIDENCE`,
     không chặn tạo case/hoàn kho, không ép COGS về 0. SERVICE là `NOT_APPLICABLE`.
3. **Hoàn kho & COGS đúng thời điểm (BCR-03).**
   - Kiểm sơ bộ không còn ghi hoàn COGS; chỉ kiểm cuối `RESTOCK` thực nhận mới
     gọi `revertSale` theo `baseQty` + phân bổ lô và ghi hoàn COGS
     `receivedBaseQty × unitCost` khi có chứng cứ.
   - `revertSale`: phân bổ lô phải khớp plan từng dòng; replay plan rỗng không
     hoàn lô lần hai; hoàn lô kiểm scope Chuỗi/Điểm/sản phẩm, thiếu `LotBalance`
     thì lỗi thay vì im lặng; movement `SALE_RETURN` mang snapshot đơn vị và
     `lot_id` khi đúng một lô. Movement `SALE` từ hold cũng mang snapshot này.
   - Trạng thái trả của đơn tính theo từng dòng (không cộng Lon với Thùng):
     mọi dòng nhận đủ → `FULLY_RETURNED`, còn lại → `PARTIALLY_RETURNED`.
   - Quota promotion không được khôi phục khi trả hàng (giữ nguyên quyết định Đợt 5).
4. **Idempotency tạo case:** `clientRequestId` + hash payload; gửi lại cùng
   payload trả cùng case, khác payload → `RETURN_IDEMPOTENCY_CONFLICT`.
   Đơn nợ kết hợp tiền mặt + nợ được nhận diện qua `order_payment_allocations`
   khi xét điều kiện tạo case/kiểm cuối (phân bổ tiền hoàn là 6A-5b).

## Migration V5_152 (additive)

- `return_case_items`: cột snapshot đơn vị/cơ sở + `cost_evidence_status`,
  `unit_cost` bỏ NOT NULL, CHECK snapshot all-or-none.
- Bảng mới `return_case_item_lot_allocations` (unique theo item + lô).
- `return_cases.client_request_id/request_payload_hash` + unique index từng phần.
- `orders.cancelled_by_membership_id/cancelled_at/cancellation_reason`.
- Dòng cũ giữ NULL, NOTICE đếm dòng thiếu snapshot, không backfill suy diễn.

## Gate sau khi Lê duyệt push (tuần tự, dừng khi đỏ)

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=ReturnQuantityPlanner6A5aTest,CartCheckout6A4bTest,CartFreeze6A4aTest test
mvn test-compile -fae
# restart Core: Flyway V5_152 trên QA DB, đọc NOTICE
```

UAT tay tối thiểu: bán Thùng có promotion rồi trả 1 Thùng (tồn tăng đúng số Lon,
tổng lô khớp tổng tồn, quota không khôi phục); bán multi-lot trả từng phần hai
lần rồi lần vượt trần bị chặn; đơn thiếu giá vốn vẫn trả/hoàn kho được kèm cảnh
báo; thu ngân B không hủy/trả đơn của A, quản lý làm được kèm lý do; Void đơn
COMPLETED bị chặn sang trả hàng đầy đủ; gửi lại cùng `clientRequestId` và kiểm
cuối lặp không nhân đôi case/tồn.

## Residual đã biết

- Hoàn tiền theo từng phần thanh toán gốc (tiền mặt/chuyển khoản/nợ) chưa làm:
  6A-5b. Đường hoàn tiền hiện tại vẫn một lần toàn bộ case.
- Movement `SALE` lịch sử thiếu snapshot đơn vị giữ nguyên NULL; movement mới
  từ Frozen checkout có snapshot. Hoàn kho dòng cũ dùng snapshot trên case item.
- Giá trị tồn hoàn khi movement gốc ghi unit cost tạm 0 (thiếu chứng cứ) vẫn
  theo chứng cứ gốc; case item giữ NULL + cảnh báo, không tự chế giá vốn.
