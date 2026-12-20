# 6A-5b — Hoàn tiền theo từng phần thanh toán gốc

Trạng thái: **IMPLEMENTED_UNVERIFIED, chuẩn bị local, CHƯA PUSH**.
Baseline: `muse/order-pos-inventory-dot6` @ `1bf0801`. Migration mới: `V5_153`.
Muse tests: **NOT_RUN** (Lê chạy gate local sau khi duyệt push).

## Phạm vi

1. **Kế hoạch phân bổ khi duyệt hoàn tiền.** Số đã duyệt được phân bổ vào
   `return_refund_allocations` theo `order_payment_allocations` gốc:
   phần nợ điều chỉnh trước phần tiền (BCR-03), phần đã thu hoàn đúng kênh
   gốc (tiền mặt → tiền mặt, chuyển khoản → chuyển khoản thủ công), chia tỉ
   lệ theo phần còn lại của từng phần gốc, trần tích lũy qua nhiều case
   không vượt từng phần thanh toán gốc. Đơn cũ không có dòng phân bổ thanh
   toán dùng một phần gốc theo `orders.payment_method` + tổng đơn.
2. **Điều chỉnh nợ cho đơn kết hợp.** Trước đây chỉ đơn `paymentMethod=DEBT`
   mới giảm nợ; nay phần nợ của đơn tiền mặt/chuyển khoản + nợ cũng được
   giảm đúng phần nợ đã phân bổ. Phần nợ khách đã trả trước (điều chỉnh
   thực tế nhỏ hơn kế hoạch) chuyển thành dòng hoàn tiền mặt riêng.
3. **Quyết toán theo dòng, gom theo kênh.** `POST /{id}/disburse-refund`
   nhận thêm `allocations[]` (sequenceNo, refundMethod, moneyAccountId,
   externalReference, switchReason, switchEvidenceReference). Các dòng
   cùng kênh gom thành một lần chi/ghi nhận theo case để giữ idempotency
   Finance hiện hữu; bằng chứng ghi lại trên từng dòng. Thiếu tiền mặt trong
   ca thì chưa quyết toán chuyển khoản, case `PENDING_DISBURSEMENT`.
4. **Quản lý đổi chuyển khoản gốc sang tiền mặt** bắt buộc quyền
   `REFUND_APPROVAL` + lý do + chứng cứ; đổi kênh khác bị chặn. Không đổi
   sau khi phần tiền mặt đã quyết toán.
5. **Finance tiền mặt theo phân bổ.** `CashRefundApprovalLookup` mang tổng
   phần tiền mặt của kế hoạch; đơn `COMPLETED`/kết hợp không còn bị chặn
   bởi điều kiện cũ `PAID + CASH + một payment bằng tổng đơn`, trần là tổng
   đơn qua mọi case. `V5_153` nới `original_payment_id` nullable vì đơn
   frozen không có `payment_transactions` tiền mặt riêng.
6. **Response** trả `refundAllocations[]`; case cũ chưa có dòng phân bổ
   giữ nguyên đường một kênh cũ.

## Residual đã biết

- Quyết toán ghi sổ hai kênh tiền mặt + chuyển khoản cùng case cần
  Accounting ghi đè `postSalesReturnSettlementSplit`; chưa ghi đè thì
  fail-closed `SPLIT_RETURN_SETTLEMENT_NOT_IMPLEMENTED` + rollback, không
  ghi sai một kênh (cùng mẫu `postSplitSale` 6A-4b).
- Một case chỉ một quỹ + một mã giao dịch chuyển khoản (gom theo kênh);
  nhiều mã giao dịch cho từng dòng là bước riêng nếu cần.
- Cảnh báo vượt hạn mức nợ và ghi sổ đơn kết hợp thu + nợ vẫn là tồn dư
  6A-4b, không nằm trong bước này.

## Gate sau khi Lê duyệt push (tuần tự, dừng khi đỏ)

```bash
git fetch origin
git checkout muse/order-pos-inventory-dot6
git pull --ff-only
cd PosAdvance/posadvance-platform
mvn -Dtest=RefundAllocationPlanner6A5bTest,ReturnQuantityPlanner6A5aTest,CartCheckout6A4bTest test
mvn test-compile -fae
# restart Core: Flyway V5_153 trên QA DB, đọc NOTICE legacy cases
```

UAT tay tối thiểu: đơn tiền mặt + nợ trả một phần (nợ giảm trước, phần còn
lại chi tiền mặt); đơn chuyển khoản + nợ hoàn đúng kênh; quản lý đổi
chuyển khoản sang tiền mặt thiếu lý do/chứng cứ bị chặn, đủ thì qua; trả
từng phần hai lần không vượt từng phần gốc; bấm chi lại không nhân đôi
tiền; thiếu tiền trong ca thì chuyển khoản chưa bị quyết toán.
