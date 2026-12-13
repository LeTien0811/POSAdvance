# PRI-02 — Quản lý bảng giá và lịch

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**
Theo Modular gốc và phạm vi Owner ủy quyền TL-03. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác nhận route/schema/implementation hoặc tuân thủ pháp luật.

</aside>

## 1. Mục đích nghiệp vụ

Quản lý bảng giá và lịch. Product/quy cách hợp lệ; tính năng bảng giá nâng cao đã setup nếu sử dụng.

**Tác nhân:** Group/Merchant actor có quyền pricing.

## 2. Ví dụ thực tế

Tạo bảng giá bán buôn cho nhóm khách hợp lệ, hiệu lực từ ngày mai; giá cũ vẫn truy xuất được.

## 3. Luồng hoạt động

1. Đọc bảng giá và version theo scope, chọn đối tượng áp dụng, giá và khoảng hiệu lực.
2. Validate giá dương, currency, ưu tiên, không chồng lấn ngang mức; kiểm tra Store thuộc Merchant và cấu hình Group.
3. Hiển thị ảnh hưởng và xác nhận lịch hiệu lực; khóa/revalidate trước ghi revision mới.
4. Audit, kích hoạt đúng thời điểm theo contract; giữ revision cũ cho giao dịch lịch sử.

## 4. Business Rules

PRI-BR-01–03/05; không override Capability; không đổi giá đơn đã xác nhận.

Yêu cầu gốc được bảo toàn: Actor pricing đúng nhánh; chọn phạm vi/đơn vị, giá và hiệu lực; kiểm tra chồng lấn/ưu tiên, lưu revision, audit, kích hoạt theo thời điểm. Giá cũ giữ nguyên. Test cạnh tranh, hiệu lực biên, khác Store, không mơ hồ.

## 5. Entity và phụ thuộc

Pricebook/PriceEntry revision, Product/Unit, Group configuration, Merchant/Store.

Tham chiếu [03 · Modular Price & Promotion](../03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md). Tên logic; reuse source, không ghi repository chéo.

## 6. API

createPricebook / schedulePriceRevision / changePriceScope. Contract logic, method/route/permission code cần đối chiếu source. Xác minh actor, scope, quyền, Capability/readiness trước thao tác, không tin client.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | scope selector, product/unit, netPrice, currency, priority, effectiveFrom/To, expectedVersion |
| Output | pricebook/entry ref, revision, effective interval, validation blockers |
| Error | ErrorResponse(code,message,traceId,details theo scope) |

## 8. Service và Repository

Pricing service kiểm tra scope/overlap trong mutation; repository truy vấn interval và version; scheduler chỉ kích hoạt theo evidence, không tạo revision trùng.

## 9. Ngoại lệ và kiểm thử

PRICE_OVERLAP; INVALID_SCOPE; VERSION_CONFLICT; test thời điểm biên, hai request đồng thời, bảng giá hết hiệu lực và giá mặc định fallback hợp lệ.

Lỗi logic đề xuất; kiểm tra source trước chọn code/HTTP. VERIFY: NOT_RUN; chưa chạy build/test/migration.