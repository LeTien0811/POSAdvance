# CAT-04 — Chỉnh Sửa Danh Mục — sao chép SYSTEM và chọn Product

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Sửa metadata Category riêng hoặc tùy chỉnh SYSTEM bằng copy-on-customize và chuyển đúng các Product được chọn (phương án C).

**Tác nhân:** merchant_actor. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

Merchant A có 200 Product gán Điện tử; chọn 30, tạo Điện tử gia dụng. 30 chuyển sang bản sao; 170 và toàn bộ Merchant B giữ nguyên.

## 3. Luồng hoạt động

1. Xác minh Group/Merchant actor đúng nhánh, có quyền sửa/tạo và quyền phân loại Product tương ứng; Store không mutation.
2. Nếu Category riêng: kiểm tra ownership, validate metadata/version, cập nhật tại chỗ và audit. Không đổi code/owner/initialCategory/status.
3. Nếu SYSTEM: đọc bản nguồn ACTIVE; truy vấn Product thuộc Merchant có link nguồn hiệu lực để hiển thị preview có phân trang; hiển thị Product và Category hiện hành. Không dùng số lượng UI như bằng chứng commit.
4. Người dùng nhập metadata/code mới, chọn danh sách Product cụ thể (cho phép rỗng). Backend xác minh từng Product thuộc phạm vi, link nguồn vẫn hiệu lực và dữ liệu không thay đổi ngoài dự kiến.
5. Tạo Category mới, initialCategory=false, sourceCategoryId trỏ nguồn theo đề xuất, ownership Merchant trong transaction.
6. Chuyển đúng link đã chọn: kết thúc assignment nguồn ACTIVE, tạo assignment đích ACTIVE và audit nguyên tử; mỗi Product luôn có đúng một link hiện hành khi commit. Nếu link thay đổi, trả conflict và yêu cầu refresh.
7. Commit cả bản sao/owner/chuyển link hoặc rollback toàn bộ; trả Category mới và số Product chuyển. Không tự chọn thêm.

## 4. Business Rules

CAT-BR-03/04/06/08/11. Copy không phải override toàn Merchant; không tự copy tiếp khi hệ thống chỉnh metadata. Chọn rỗng chỉ tạo bản sao. Chỉ chuyển link nguồn của Product đã chọn; Product status/giá/tồn không đổi. Bản gốc bất biến trong UC này. Kiểm tra permission Product trên từng đối tượng; Category sở hữu link.

## 5. Entity và phụ thuộc

Category, CategoryMerchantAssignment, CategoryProductAssignment (đều thuộc Category); Product Module API/port, Authorization, Merchant. Không ghi bảng Product trực tiếp.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

PATCH /merchants/{merchantId}/categories/{categoryId}; GET /merchants/{merchantId}/categories/{sourceId}/copy-impact; POST /merchants/{merchantId}/categories/{sourceId}/copy

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | UpdateCategoryRequest như CAT-03; CopyCategoryRequest: name?,description?,code?,selectedProductIds:String[],expectedSourceVersion?; selectedProductIds rỗng hợp lệ, không mặc định all. Preview: q,page,size. |
| Output | CategoryDto hoặc CopyCategoryResult: category,sourceCategoryId,movedProductCount; ImpactPage: productId,sku,name,categoryId, page metadata (scope). |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category service điều phối tạo và copy; Category sở hữu link, xác minh Product qua public contract/port và điều phối preview/revalidate/move. Lock theo thứ tự thống nhất Category và Product/link, xác minh lại scope/version; tránh deadlock với CAT-05/06. Transaction đồng bộ; nếu batch quá lớn, giới hạn cần review thay vì commit từng phần âm thầm. Idempotency request chống clone trùng; audit trước/sau từng link.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** CATEGORY_NOT_FOUND 404; OUT_OF_BRANCH/PERMISSION_DENIED 403; CATEGORY_INACTIVE/CATEGORY_CODE_CONFLICT/INVALID_CATEGORY_ASSIGNMENT/CONCURRENT_MODIFICATION 409; INVALID_REQUEST 400. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** Chọn 0/30/200; mỗi Product đúng một link ACTIVE; Merchant B ID chèn vào request bị từ chối toàn bộ; source đổi hoặc link bị gỡ sau preview conflict; rollback clone nếu link fail; retry không duplicate; mã trùng; race ngưng nguồn/gán Product; không đổi lịch sử.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.