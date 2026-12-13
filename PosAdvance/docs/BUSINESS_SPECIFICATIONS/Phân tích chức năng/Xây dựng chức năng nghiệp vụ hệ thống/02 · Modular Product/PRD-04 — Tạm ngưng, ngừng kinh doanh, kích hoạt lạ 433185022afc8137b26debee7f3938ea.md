# PRD-04 — Tạm ngưng, ngừng kinh doanh, kích hoạt lại

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH · REVIEW REQUIRED**

Theo TL-03 và đặc tả Modular Product đã lưu. Contract logic; tên API/DTO/schema cần Antigravity đối chiếu source. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN.

</aside>

## 1. Mục đích nghiệp vụ

Tạm ngưng, ngừng kinh doanh, kích hoạt lại. Actor quản trị; kiểm tra trạng thái/version.

**Tác nhân:** Group/Merchant actor có quyền quản trị vòng đời.

## 2. Ví dụ thực tế

Mặt hàng nhớt cần tạm ngưng vì lỗi nhãn; đơn đang giao vẫn hoàn tất. Sau đó ngừng kinh doanh khi xử lý nghĩa vụ.

## 3. Luồng hoạt động

1. Đọc Product, trạng thái/version và impact; xác minh quyền.
2. Nếu tạm ngưng, xác nhận INACTIVE và audit, chặn bán mới, giữ nghĩa vụ đã xác nhận.
3. Nếu ngừng kinh doanh, yêu cầu INACTIVE trước, kiểm tra nghĩa vụ, tồn và kỳ áp dụng qua module sở hữu; hiển thị blockers.
4. Xử lý blockers ngoài transaction qua luồng hợp lệ; xác nhận, khóa/recheck impact và cập nhật businessStatus.
5. Kích hoạt lại theo policy hiện hành: Category ACTIVE, giá/VAT, tracking/readiness hợp lệ; không tự khôi phục nghĩa vụ đã hủy.

## 4. Business Rules

PRD-BR-07/08; CAT-BR-05/06; không hard delete/cascade; không tự áp quý cho mọi Product.

**Yêu cầu nghiệp vụ đã lưu tại Modular (giữ đầy đủ):** Actor quản trị; kiểm tra trạng thái/version. INACTIVE chặn bán mới; giữ fulfillment đã xác nhận. Ngừng kinh doanh yêu cầu INACTIVE và kiểm tra nghĩa vụ/kỳ thích hợp, xử lý tồn theo Stock; recheck khi ghi; audit. Kích hoạt lại xác minh Category và dữ liệu hiệu lực. Test còn nghĩa vụ bị chặn, Order cũ vẫn giao/hoàn trả được, không xóa lịch sử.

## 5. Entity và phụ thuộc

Product lifecycle, Category, Pricing, Tax, Inventory/Stock, Order obligations, Accounting period evidence.

Tham chiếu [02 · Modular Product](../02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md). Không ghi repository chéo module; không mặc định tạo bảng mới.

## 6. API

precheckLifecycle / deactivate / discontinue / reactivate. Contract logic, route/method/permission code cần đối chiếu source; backend kiểm tra identity, scope, permission, capability/readiness. Không dùng View/Action làm bằng chứng quyền.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | productId, action, expectedVersion, reason, confirmation |
| Output | status, businessStatus, blockers trong scope, version, audit reference |
| Error | ErrorResponse(code, message, traceId, details phù hợp scope) |

## 8. Service và Repository

Product service điều phối kiểm tra qua API module sở hữu; precheck không đủ để commit, kiểm tra lại dưới lock; không ghi chéo.

## 9. Ngoại lệ và kiểm thử

INVALID_TRANSITION; ACTIVE_REQUIRED_FOR_SALE; OBLIGATIONS_PENDING; PERIOD_RESTRICTED; CATEGORY_INVALID. Test Order đang giao vẫn xử lý; còn nghĩa vụ chặn ngừng; không xóa lịch sử; sai scope từ chối.

Các code trên là ứng viên logic, không xác nhận tên hiện hữu. Kiểm thử nguồn cần bổ sung theo Gap Analysis; chưa chạy build/test/migration.