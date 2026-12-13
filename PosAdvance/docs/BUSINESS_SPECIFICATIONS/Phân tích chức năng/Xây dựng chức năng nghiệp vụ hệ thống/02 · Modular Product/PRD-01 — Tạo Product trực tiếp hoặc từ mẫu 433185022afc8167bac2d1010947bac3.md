# PRD-01 — Tạo Product trực tiếp hoặc từ mẫu

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Tạo Product trực tiếp hoặc từ mẫu. Actor có quyền catalog; Merchant hợp lệ, Category ACTIVE, VAT hợp lệ và giá dương.

**Tác nhân:** Group/Merchant actor có quyền tạo catalog; System mẫu chỉ là nguồn đọc.

## 2. Ví dụ thực tế

Chủ cửa hàng chọn mẫu nước suối, chọn Category của Merchant, đơn vị chai, giá trước VAT 10.000đ và mức thuế hợp lệ. Một lần xác nhận tạo mặt hàng có thể bán.

## 3. Luồng hoạt động

1. Xác minh actor, Member, scope Merchant, Capability catalog và readiness cần thiết; không tin owner từ form.
2. Nếu chọn initialProduct, đọc mẫu ACTIVE, chỉ copy metadata cho phép và để người dùng xác nhận lại Category, đơn vị, giá, VAT; nếu tạo trực tiếp thì nhập dữ liệu.
3. Validate name, kind, đúng một Category ACTIVE hợp lệ, baseUnit, giá dương, danh mục thuế hiệu lực, SKU/barcode nếu có; kiểm tra uniqueness trong Merchant.
4. Khóa/revalidate các điều kiện cạnh tranh theo contract thực tế; tạo Product mới, ownership, Category assignment qua Category và giá ban đầu qua Pricing trong cùng transaction nội bộ.
5. Commit, ghi audit, trả DTO cùng giá/version; khi thất bại rollback cả ba phần; retry cùng key/payload không tạo trùng.

## 4. Business Rules

PRD-BR-01–04,08; CAT-BR-06/11; PRI-BR-01. Không sao chép owner/assignment hay giá/VAT mẫu mặc định.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** Actor có quyền catalog; Merchant hợp lệ, Category ACTIVE, VAT hợp lệ và giá dương. Nhập/xác nhận dữ liệu tối thiểu; nếu chọn mẫu chỉ copy metadata, xác nhận lại giá/VAT/Category; backend kiểm tra quyền, mã, đơn vị, tạo Product + Category link + giá ban đầu nguyên tử. Lỗi bất kỳ rollback; retry idempotent. Output Product mới, không tham chiếu mẫu để thực thi. Test: thiếu Category/VAT/giá bị chặn; dịch vụ không mã vẫn hợp lệ; cùng barcode khác Merchant hợp lệ, trùng trong Merchant bị chặn.

## 5. Entity và phụ thuộc

Product, ProductUnit nếu cần, initialProduct, CategoryProductAssignment (Category), PriceEntry (Pricing), Tax classification (Tax).

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

createProduct / copyFromInitialProduct (command logic; một thao tác form).. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | name, kind, categoryId, baseUnit, netPrice, taxSelectionRef; sku/barcode và initialProductRef tùy chọn; idempotency key |
| Output | productId, ownerScope, category projection, unit, netPrice/revision, tax selection, status/version |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

Product command service phối hợp Category và Pricing qua public contract cùng DB transaction; repository Product enforce unique theo Merchant, không tự ghi bảng Category/Price.

## 9. Ngoại lệ và kiểm thử

VALIDATION_ERROR; CATEGORY_INVALID; TAX_RULE_INVALID; PRICE_INVALID; CODE_CONFLICT; OUT_OF_SCOPE; IDEMPOTENCY_CONFLICT. Rollback khi Pricing lỗi; hai Merchant dùng cùng barcode được, cùng Merchant trùng bị chặn; dịch vụ không mã vẫn tạo; không tạo bản sao trùng.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.