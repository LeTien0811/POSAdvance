# STK-05 — Kiểm kê và điều chỉnh

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Kiểm kê và điều chỉnh. Phạm vi kiểm kê/mốc xác định, kỳ mở, quyền điều chỉnh.

**Tác nhân:** Store actor kiểm kê; approver/manager có quyền điều chỉnh.

## 2. Ví dụ thực tế

Sổ có 100 chai, đếm thực tế 98; ghi chênh −2 sau kiểm tra giao dịch phát sinh.

## 3. Luồng hoạt động

1. Tạo session/phiếu kiểm kê và snapshot phạm vi/mốc; thu count thực tế và tình trạng hàng.
2. Đối chiếu movement giữa mốc và thời điểm xác nhận; tính discrepancy theo baseQty/lot.
3. Giải trình, duyệt nếu áp dụng; khóa/revalidate không có biến động chưa xét.
4. Post adjustment qua Inventory có reason/source, giữ count evidence và audit; không sửa balance trực tiếp.

## 4. Business Rules

STK-BR-02/06; INV-BR-03/08; không tự coi chênh là hao hụt hợp lệ.

Yêu cầu gốc được bảo toàn: Chốt phạm vi/mốc, nhập lượng thực tế và tình trạng; đối chiếu movement phát sinh, tính chênh lệch; duyệt và post adjustment có lý do; không overwrite balance. Test concurrent sale, thừa/thiếu, kỳ khóa.

## 5. Entity và phụ thuộc

CountEvidence, Stock adjustment voucher, Inventory movements/balance/lot, Accounting period.

Tham chiếu [04 · Modular Stock](../04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

startCount / recordCount / approveAndPostAdjustment. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | scope/time snapshot, countedQty/unit/lot, discrepancy reason/evidence, version |
| Output | count result, discrepancy, adjustment/movement refs, status |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Stock service reconcile snapshot; Inventory thực thi adjustment và lock; check period tại commit.

## 9. Ngoại lệ và kiểm thử

COUNT_STALE; APPROVAL_REQUIRED; PERIOD_LOCKED; test sale concurrent, thừa/thiếu, rollback và retry.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.