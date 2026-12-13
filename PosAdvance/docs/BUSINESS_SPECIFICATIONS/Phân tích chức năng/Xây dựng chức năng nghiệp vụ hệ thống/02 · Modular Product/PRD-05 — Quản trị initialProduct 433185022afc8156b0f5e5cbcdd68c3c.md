# PRD-05 — Quản trị initialProduct

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Quản trị initialProduct. System actor có quyền tạo/sửa/ngưng mẫu, kiểm tra Category SYSTEM nếu mẫu là Product, không sửa bản sao Merchant.

**Tác nhân:** System actor có quyền quản trị mẫu; Merchant actor chỉ tìm và sao chép.

## 2. Ví dụ thực tế

System ngưng mẫu nước suối cũ; Product Merchant đã sao chép vẫn bán theo dữ liệu riêng.

## 3. Luồng hoạt động

1. Xác minh System actor và quyền quản trị; đọc/tạo mẫu với metadata phù hợp.
2. Nếu mẫu là Product trong catalog hệ thống, xác minh đúng một Category SYSTEM ACTIVE theo quyết định TL-03.
3. Lưu mẫu hoặc revision/status, giữ identity và audit; không cập nhật bản sao Merchant.
4. Merchant query mẫu ACTIVE theo projection; chọn mẫu dẫn sang PRD-01 và xác nhận dữ liệu riêng.
5. Ngưng mẫu chặn copy mới, không làm thay đổi Product đã copy, lịch sử truy vết giữ nguyên.

## 4. Business Rules

PRD-BR-01/02/04/08; initialProduct không là mặt hàng kinh doanh trực tiếp, không tự share ownership.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** System actor có quyền tạo/sửa/ngưng mẫu, kiểm tra Category SYSTEM nếu mẫu là Product, không sửa bản sao Merchant. Search chỉ mẫu hợp lệ; Merchant copy qua PRD-01. Test ngưng mẫu không đổi bản sao.

## 5. Entity và phụ thuộc

initialProduct representation (cần source audit), Category SYSTEM, Product source ref tùy chọn.

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

createInitialProduct / updateInitialProduct / deactivateInitialProduct / searchInitialProducts. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | template metadata, categoryRef nếu áp dụng, expectedVersion, status action |
| Output | templateId, metadata, status, version; không expose dữ liệu Merchant |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

System catalog service riêng theo quyền; repository scope SYSTEM; Product copy command tạo bản ghi độc lập; không propagate update.

## 9. Ngoại lệ và kiểm thử

PERMISSION_DENIED; TEMPLATE_INACTIVE; CATEGORY_INVALID; VERSION_CONFLICT. Test Merchant không tạo mẫu SYSTEM, ngưng mẫu không đổi bản sao, mẫu không tham gia Order/kho.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.