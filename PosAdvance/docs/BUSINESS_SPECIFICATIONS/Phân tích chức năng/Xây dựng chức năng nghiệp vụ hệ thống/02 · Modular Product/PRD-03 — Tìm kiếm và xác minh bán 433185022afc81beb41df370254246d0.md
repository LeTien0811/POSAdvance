# PRD-03 — Tìm kiếm và xác minh bán

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Tìm kiếm và xác minh bán. Xác minh workspace, lọc catalog Merchant, trạng thái và quyền trước count/page.

**Tác nhân:** Store actor có quyền bán/đọc; Group/Merchant actor quản lý; Order consumer.

## 2. Ví dụ thực tế

Quét barcode thùng nước tại POS xác định đúng Product và quy cách, không hiện giá vốn.

## 3. Luồng hoạt động

1. Xác minh workspace và quyền đọc theo mục đích; phân giải Merchant từ Store thật.
2. Áp bộ lọc scope trước count/page; ở POS chỉ Product ACTIVE, đang bán, đúng readiness.
3. Tìm theo tên/mã/barcode; barcode xác định duy nhất quy cách hợp lệ, nếu mơ hồ trả lỗi.
4. Lấy Category, giá hiệu lực, VAT lựa chọn và đơn vị qua projection; trả dữ liệu tối thiểu theo quyền, không cost trên POS.
5. Order xác minh lại tại confirm, không coi kết quả search là quyền hoặc giá giữ chỗ.

## 4. Business Rules

PRD-BR-01–05/07/08; AUTH-11. Query không làm thay đổi dữ liệu, không rò count ngoài nhánh.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** Xác minh workspace, lọc catalog Merchant, trạng thái và quyền trước count/page. Quét barcode xác định đúng quy cách, trả Product, đơn vị, giá hiệu lực, VAT lựa chọn, readiness; không trả giá vốn cho POS. Không tìm thấy hoặc mơ hồ không tự chọn. Test INACTIVE không hiện POS, Store khác Merchant không đọc.

## 5. Entity và phụ thuộc

Product/ProductUnit; Category projection; Pricing quote; Tax classification; Authorization scope.

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

searchProducts / resolveBarcode / getSellableProduct. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | searchText/barcode, page/size/sort, mục đích đọc, workspace đã xác minh |
| Output | page of productId/name/category/unit/price/tax/status/readiness; barcode match duy nhất hoặc lỗi |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

Repository filter tenant/status trước paging; consumer API đọc projection tối thiểu; Pricing/Tax resolve theo context; không query N+1 không cần thiết.

## 9. Ngoại lệ và kiểm thử

NOT_FOUND; AMBIGUOUS_BARCODE; OUT_OF_SCOPE; NOT_SELLABLE; PRICE_UNAVAILABLE. Test INACTIVE không POS; query Merchant khác không lộ; lịch sử vẫn đọc đúng quyền.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.