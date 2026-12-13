# PRI-03 — Gợi ý từ giá nhập

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Gợi ý từ giá nhập. Có cost evidence hợp lệ và permission riêng; chưa tự đổi giá.

**Tác nhân:** Actor có quyền xem cost và quản lý giá.

## 2. Ví dụ thực tế

Cost 8.000đ, markup 25% gợi ý giá 10.000đ; người quản lý xác nhận hoặc sửa trước khi áp dụng.

## 3. Luồng hoạt động

1. Lấy cost có nguồn, đơn vị và thời điểm phù hợp; nếu thiếu trả không có gợi ý.
2. Chọn markup trên cost hoặc số tiền cộng, phân biệt margin trên giá bán; tính decimal.
3. Hiển thị cost/gợi ý cho actor đủ quyền; không gửi cost sang POS.
4. Người quản lý xác nhận giá trước VAT và thời điểm, chuyển PRI-02; không tự kích hoạt.

## 4. Business Rules

PRI-BR-01/03/04/05; cost không phải price; không lấy ngẫu nhiên lot làm giá POS.

Yêu cầu gốc được bảo toàn: Người có quyền đọc cost từ chứng từ/lô hợp lệ, chọn markup hoặc số cộng, nhận gợi ý; xác nhận giá trước VAT và hiệu lực; không cập nhật tự động. Test lô A/B khác cost nhưng POS cùng giá đã chốt.

## 5. Entity và phụ thuộc

Inventory/Stock cost evidence (read contract), Pricing, Product unit.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

suggestPrice / confirmPriceRevision. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | product/unit, costEvidenceRef, markup or amount, desired effective time |
| Output | cost evidence scoped, suggested net price, confirmed revision nếu xác nhận |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Pricing service gọi read port cost, không sửa tồn; confirm dùng invariant PRI-02.

## 9. Ngoại lệ và kiểm thử

COST_UNAVAILABLE; FORBIDDEN_COST; INVALID_MARKUP; test 8.000×1,25, lot cost khác vẫn giữ giá POS, actor thiếu quyền không thấy cost.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.