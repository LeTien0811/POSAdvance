# Checklist UAT — Category/Role Phase 1

> Trạng thái: **IMPLEMENTED_UNVERIFIED** — tests phía Muse
> **NOT_RUN**. Không merge/deploy trước Owner UAT
> (DEC-QUALITY-01 Rev 3). Media Phase 2 không đụng trong phase này.

## 1. Chuỗi commit (nhánh `muse/system-roles-catalogue`, baseline `d0ee3fa`)

| # | Nội dung | SHA |
|---|---|---|
| 1/4 | Backend thay thế danh mục hệ thống + V5_139 + test | `aa4ac35` |
| 2/4 | Shared card/status-text/collectAllPages + modal thay thế System Portal | `f7032c7` |
| 3/4 | Merchant Category nhãn Sao chép/Tạo mới/Ngưng hoạt động/Kích hoạt, thuật ngữ Owner, badge Role chỉ chữ | `6e81437` |
| 4/4 | PgTest V5_139 + tài liệu này | commit chứa file này |

## 2. Thiết kế thay thế danh mục hệ thống (giới hạn đã chốt)

- Đích bắt buộc là danh mục hệ thống ACTIVE khác nguồn; danh mục
  riêng của Chuỗi Kinh Doanh trả 404, đích đã ngưng trả 400.
- Chuyển toàn bộ phụ thuộc trong một transaction: Product ACTIVE +
  INACTIVE (gắn trực tiếp hoặc qua `initial_product`, khử trùng dòng
  assignment đã có ở đích) và mọi ProductTemplate (PUBLISHED + trạng
  thái khác, tránh mẫu nháp trỏ vào danh mục đã ngưng). Preview chỉ
  hiện số tổng hợp, không lộ Chuỗi Kinh Doanh/sản phẩm.
- Khóa Category nguồn/đích `FOR UPDATE` theo categoryId tăng dần →
  Product tăng dần → assignment → template; đếm lại bằng 0 mới ngưng,
  còn sót thì rollback toàn bộ. Reason bắt buộc 1..500,
  expectedVersion bắt buộc, audit `REPLACE_AND_INACTIVATE` kèm
  replacement/movedProductCount/movedTemplateCount (V5_139).
- Giới hạn: bản sao danh mục riêng đã Sao chép trước đó không có liên
  kết với danh mục mẫu nên không tự chuyển; ngưng thường (không thay
  thế) bị chặn khi còn bất kỳ phụ thuộc nào, kể cả đã ngưng/nháp.

## 3. Lệnh Owner build/test (tuần tự, RAM thấp)

```powershell
git fetch origin
git checkout muse/system-roles-catalogue
git pull
git log -n 6 --oneline

# Backend: test Category/System trước, rồi toàn bộ
cd PosAdvance\posadvance-platform
mvn -Dtest="Category*Test,SystemCategory*Test,CanonicalCatalogEndpointPermissionTest" test
mvn clean test

# PgTest (cần DB QA đã áp tới V5_139 sau restart Core mục 4;
# thiếu env thì tự skip — skip không phải PASS)
$env:QA_CORE_DB_USER = "<user QA local>"
$env:QA_CORE_DB_PASSWORD = "<mật khẩu QA local>"
mvn -Dtest="CategoryOwnerMigrationPgTest,CategoryConcurrencyPgTest" test

# Frontend hai portal
cd ..\..\MerchantPosAdvanceUi
npm ci
npm run test:system
npm run build:system
npm run test:merchant
npm run build:merchant
```

## 4. Restart + UAT

1. Sao lưu DB QA, restart Core để Flyway áp V5_139 (chỉ thêm cột
   audit nullable), restart Gateway nếu đang chạy bản cũ.
2. System Portal → Danh mục hệ thống: chọn danh mục ACTIVE còn sản
   phẩm/mẫu phụ thuộc → Ngưng hoạt động: preview đúng breakdown,
   chưa chọn đích/reason thì không xác nhận được; chọn đích ACTIVE +
   reason → thành công, banner báo số sản phẩm/mẫu đã chuyển, danh
   mục nguồn Đã ngưng (chữ đỏ), sản phẩm/mẫu nay thuộc danh mục đích.
   Thử đích đã ngưng, reason trống, sửa đồng thời (409 version).
3. Merchant Portal → Danh mục mẫu: Sao chép (chọn/không chọn sản
   phẩm, nạp lỗi khóa lưu + thử lại). Quản lý danh mục: Tạo mới,
   Ngưng hoạt động kèm thay thế khi còn sản phẩm (reason tùy chọn),
   Kích hoạt. Hệ Thống Kinh Doanh/Điểm Kinh Doanh chỉ đọc, banner
   đúng thuật ngữ, không hiện GROUP/MERCHANT/STORE.
4. Role & Phân quyền (Merchant) + System Roles: cột trạng thái chỉ
   chữ xanh Đang hoạt động/đỏ Đã ngưng, không ô tròn/chấm; nhãn phạm
   vi Hệ Thống Kinh Doanh/Chuỗi Kinh Doanh/Điểm Kinh Doanh.
5. Đổi WorkingContext/lọc khi modal đang mở: modal đóng, không kẹt
   đang lưu, dữ liệu context cũ không đổ sang context mới.
