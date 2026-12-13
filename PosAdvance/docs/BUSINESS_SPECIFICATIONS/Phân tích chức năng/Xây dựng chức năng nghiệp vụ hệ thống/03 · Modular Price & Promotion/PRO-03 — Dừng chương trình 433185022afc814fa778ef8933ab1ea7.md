# PRO-03 — Dừng chương trình

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Dừng chương trình. Promotion hiện hành; xác định nghĩa vụ đã phát sinh và rule dừng hợp lệ.

**Tác nhân:** Actor có quyền quản trị chương trình.

## 2. Ví dụ thực tế

Dừng ưu đãi cuối tuần trước hạn nhưng đơn đã xác nhận vẫn giữ giá đã chốt.

## 3. Luồng hoạt động

1. Đọc revision, usage và nghĩa vụ trong scope.
2. Hiển thị impact lên đơn đã xác nhận, claim và loyalty nếu có; không tự hủy nghĩa vụ.
3. Xác nhận lý do/thời điểm dừng; recheck version và update trạng thái/hiệu lực.
4. Chặn quote/claim mới không hợp lệ, xử lý return theo snapshot cũ; giữ audit.

## 4. Business Rules

PRO-BR-02/03/04/05; không tính lại lịch sử hoặc xóa chương trình đã dùng.

Yêu cầu gốc được bảo toàn: Xác minh quyền, hiệu lực và nghĩa vụ đã phát sinh; chặn ưu đãi mới, giữ Order đã xác nhận và nghĩa vụ điểm thưởng; xử lý return theo snapshot. Test ngừng không tính lại lịch sử.

## 5. Entity và phụ thuộc

Promotion revision, usage/claim, Order snapshot, loyalty obligation.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

stopPromotion. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | promotionRef, reason, effectiveAt, expectedVersion |
| Output | status, effective time, impact/obligation refs, version |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Promotion command kiểm tra lifecycle và concurrent checkout; dừng chỉ hiệu lực giao dịch mới, không sửa Order.

## 9. Ngoại lệ và kiểm thử

INVALID_TRANSITION; VERSION_CONFLICT; OBLIGATIONS_PENDING nếu rule yêu cầu; test dừng giữa quote/confirm, Order cũ và return giữ snapshot.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.