# CAT-10 — Lấy danh mục theo danh sách CategoryIDs

<aside>
📌

**THIẾT KẾ NGHIỆP VỤ · REVIEW REQUIRED · SOURCE NOT VERIFIED · VERIFY NOT RUN**

Quyết định nghiệp vụ theo Owner 11/12/2026 — DEC-CAT-01–05, Single-Category bắt buộc từ khi tạo Product; API, DTO, lỗi, service/repository và test là đề xuất, không phải source đã triển khai. Các điều kiện RECOMMENDED / NEEDS_DECISION theo trang cha vẫn cần review.

</aside>

## 1. Mục đích nghiệp vụ

Batch resolve metadata hoặc kiểm tra khả dụng Category từ danh sách ID do consumer đưa vào.

**Tác nhân:** system_product. Chỉ thực hiện trong permission và scope đã xác minh.

## 2. Ví dụ thực tế

Product cần resolve 20 Category IDs để hiển thị hoặc kiểm tra gán; chỉ trả SYSTEM và Category riêng cùng Merchant.

## 3. Luồng hoạt động

1. Nhận context scope và danh sách categoryIds; validate size/format/purpose.
2. Query theo ID và scope SYSTEM/owner Merchant, tùy purpose lọc trạng thái (gán mới chỉ ACTIVE).
3. Trả map DTO cho các ID hợp lệ; trong validation mutation nếu thiếu/sai scope/inactive thì reject toàn bộ theo rule CAT-06. Batch nhiều ID phục vụ nhiều Product, không cho một Product có nhiều Category.
4. Không tạo assignment, không đổi metadata.

## 4. Business Rules

CAT-BR-02/05. Không leak existence/metadata của Category ngoài scope; không suy ownership qua code. Current metadata không thay thế snapshot lịch sử; read historical có quyền và policy riêng.

## 5. Entity và phụ thuộc

Category, CategoryMerchantAssignment; Authorization, Merchant; Product consumer.

Tham chiếu [01 · Modular Category](../01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) và [Xây Dựng quản lý hệ thống của Người Dùng](../../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md).

## 6. API

Internal query getCategoriesByIds(context,categoryIds,purpose); internal validateAssignableCategories(context,categoryIds) nếu cần reuse.

Contract logic đề xuất dưới /api/v1; route, permission code, field/version, error và repository phải đối chiếu source trước implementation. Internal Module API không phải public endpoint. Actor lấy từ CurrentActorContext; scope xác minh thực thể thật, không tin client. Không truy cập repository module khác.

## 7. DTO

| Hướng | Contract logic |
| --- | --- |
| Input | CategoryBatchQuery: categoryIds:String[], purpose:DISPLAY/ASSIGN (enum ứng viên). |
| Output | `Map<String,CategoryDto>` cho ID hợp lệ hoặc validation result theo policy; lỗi an toàn không phân biệt ngoài scope. |
| Error | ErrorResponse(code:String,message:String,traceId:String,details?:Map) |

## 8. Service và Repository

Category query service bulk fetch projection với owner/status predicates; size limit, dedup read có thể áp dụng; không dùng cache bỏ qua tenant/status. Mutation caller revalidate trong transaction.

## 9. Ngoại lệ và kiểm thử

**Lỗi đề xuất:** INVALID_REQUEST 400; PERMISSION_DENIED/OUT_OF_BRANCH 403; CATEGORY_NOT_FOUND 404; CATEGORY_INACTIVE 409. Không lộ dữ liệu ngoài nhánh; dùng chuẩn lỗi thực tế của hệ thống sau review.

**Acceptance / test cases:** Batch SYSTEM+A; B ID không lộ; INACTIVE bị reject cho ASSIGN; missing, empty, duplicate, limit; đúng map, không N+1, revalidate race trước gán.

**Trạng thái kiểm thử:** NOT RUN. Không có bằng chứng source, build, migration hoặc runtime trong lượt tài liệu này.