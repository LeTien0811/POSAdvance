# STK-07 — Hủy/điều chỉnh và tra cứu

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Hủy/điều chỉnh và tra cứu. Phiếu đúng scope, version; với posted cần kỳ và căn cứ sửa sai.

**Tác nhân:** Actor có quyền quản trị/tra cứu phiếu.

## 2. Ví dụ thực tế

Hủy phiếu nhập nháp không tác động tồn; phiếu đã post sai phải điều chỉnh có chứng cứ.

## 3. Luồng hoạt động

1. Tra cứu scope và trạng thái trước pagination; phân biệt draft/posted.
2. Draft hủy theo quyền, không movement; posted không sửa/xóa, hiển thị luồng đảo hoặc adjustment hợp lệ.
3. Xác minh source, lượng còn đảo, kỳ, lý do và approval; post correction idempotent qua Inventory.
4. Giữ liên kết original/correction và audit; in/tải lịch sử theo quyền, kể cả sau tắt kho.

## 4. Business Rules

STK-BR-02/06/07; không xóa posted hoặc dùng hủy bỏ nghĩa vụ.

Yêu cầu gốc được bảo toàn: Draft hủy không movement; posted chỉ đảo/điều chỉnh theo kỳ và quyền, giữ source; xem/in/xuất theo scope. Test không sửa posted, retry đảo không trùng, lịch sử vẫn đọc sau tắt kho.

## 5. Entity và phụ thuộc

StockVoucher/reversalRef, Inventory movement, Document, Accounting period.

Tham chiếu [04 · Modular Stock](../04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

cancelDraft / reverseVoucher / queryVouchers / printVoucher. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | voucherRef, action, reason, expectedVersion, filter/page |
| Output | status/correction refs hoặc scoped page, document ref |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Stock kiểm tra transition và source remaining; Inventory bù hợp lệ; Document render snapshot, không tính lại.

## 9. Ngoại lệ và kiểm thử

ALREADY_POSTED; REVERSAL_NOT_ALLOWED; PERIOD_LOCKED; test draft cancel không movement, duplicate reversal, lịch sử vẫn đọc, sai Store.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.