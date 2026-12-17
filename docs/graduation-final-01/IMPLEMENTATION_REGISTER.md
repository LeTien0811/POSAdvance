# POS ADVANCE — Implementation Register (GRADUATION-FINAL-01)

HEAD bàn giao: **`eb97671`** · Branch `muse/graduation-release-candidate` · PR #3 draft
(chưa merge/rebase/deploy). Migration mới nhất **V5_110**; `V5_74` reserved.
Checklist chạy trên máy Owner: `LOCAL_BUILD_UAT.md` + `preflight.sql` cùng thư mục
(không phụ thuộc workspace nội bộ).

## Phân loại trạng thái

| Trạng thái | Ý nghĩa |
|---|---|
| IMPLEMENTED_UNVERIFIED | Đã có trong source candidate, chưa có bằng chứng build/test/runtime |
| VERIFIED | Chỉ khi có bằng chứng thực thi (hiện chưa mục core nào đạt) |
| BLOCKED_BY_ENVIRONMENT | Maven/Java download bị chặn (`other_tcp` Deny) → compile/test/migration NOT_RUN |
| AWAITING_OWNER_DECISION | Quyết định nghiệp vụ/pháp lý chưa duyệt, không tự suy diễn |
| IMPLEMENTATION_PENDING | Đã duyệt nhưng chưa triển khai (nêu rõ bên dưới) |

## Đã triển khai (IMPLEMENTED_UNVERIFIED, tests NOT_RUN trừ ghi chú)

- **IAM/Authorization/tenant:** canonical permission catalog từ consumer (seed chỉ
  khi có endpoint proof, còn lại PLANNED/UNRESOLVED fail-closed), grant
  classification REDELEGABLE/PROTECTED/SERVICE_ONLY/SYSTEM_ONLY/NULL, capability
  Selected/Enabled/Readiness/Effective tách biệt, WorkingContext + tenant scope
  backend, switch WorkingContext chỉ tới Store trong visible stores, session
  `storeId` null trả JSON null.
- **Catalog/Product/Inventory:** ProductTemplate canonical + adopt chống trùng,
  Product Type cố định, Business Activity, category replacement có khóa +
  status wiring FE (đổi trạng thái/code/activityCode lưu thật, lỗi 409 hiện
  hướng dẫn), SERVICE không theo dõi tồn ở mọi đường tạo/copy, Store Selling
  Policy qua Merchant module API (không SQL xuyên schema), lot priority thủ công.
- **Module boundary:** StoreSelling qua `MerchantStoreAssignmentApi`,
  ProductManagement qua Category query APIs (batch, không N+1); Accounting/
  Finance/Tax chạm schema của mình, cross-module qua `.api`.
- **Order/POS/Finance:** giá không fallback 0, snapshot giá/VAT/COGS bất biến,
  POS cash confirm vào MoneyAccount idempotent fail-closed, cashbook/transfer
  idempotency + BCR-01 outcome reconciliation (không manual discard).
- **Debt BCR-02 + legacy:** phân bổ thủ công (không FIFO), legacy repayment
  chưa/phân bổ một phần chặn thu/điều chỉnh mới tới khi đối soát thủ công đúng
  tổng từng entry (Web UI + Mobile cảnh báo), trigger V5_109 tổng credit ≤
  tổng CHARGE, V5_110 DELETE sổ nợ bất biến + scope cũ khi chuyển CHARGE.
- **Returns BCR-03:** recognition/settlement tách, VAT từ snapshot lũy kế có
  trần, COGS chỉ RESTOCK khi nhận hàng thật, giảm nợ đúng CHARGE gốc, refund
  phần còn lại, manual bank refund có bằng chứng (không giả lập provider).
- **Accounting/Tax:** mapping versioned DRAFT→APPROVED→RETIRED, validate COA
  active/postable + bản chất category/nature theo vai trò + không trùng mã hai
  vai trò + chống APPROVED chồng lấn (service lock và trigger V5_110), posting
  obligation bền vững + retry/recovery, COGS từ snapshot (null = thiếu bằng
  chứng, không phải 0), tax aggregation DRAFT + returns netting + completeness
  DEBT AWAITING_PAYMENT/thiếu bằng chứng VAT hiển thị trên UI, đối soát VAT
  toàn kỳ. Không tự động nộp tờ khai.
- **Mobile (workstream độc lập):** system-browser auth + PKCE S256 thật
  (verifier một lần, code tiêu huỷ khi sai verifier), SESSION cookie qua
  resolver bean, CSRF bootstrap, logout clear cookie/context, AppShell wiring
  typed DTO, response lệch contract báo lỗi thay vì rỗng/0, stale-context guard.
  Flutter từng analyze sạch + 19/19 test trên bản local trước các batch gần
  nhất — cần chạy lại tại HEAD này.
- **Migration integrity:** V5_75–V5_110 additive (ngoại lệ V5_85 predicate đã
  được Owner duyệt sửa), preflight read-only chạy được khi thiếu bảng
  allocation/entry, kiểm tra allocation scope/loại/tổng, legacy một phần, tổng
  công nợ lịch sử, mapping chồng lấn, delegable lệch classification, V5_85
  checksum reconciliation.

## Chưa hoàn thành / chờ quyết định

- **BLOCKED_BY_ENVIRONMENT:** compile/test/build/migration runtime toàn bộ
  backend + Angular; gateway route precedence, SESSION cookie đọc lại, XSRF
  sau exchange, DTO mobile đối chiếu backend thật — cần Local Build/UAT.
- **AWAITING_OWNER_DECISION:** tax point/kỳ pháp lý chính thức; catalog
  PLANNED codes chưa consumer (seed = fake readiness, không seed); session
  revocation/toàn thiết bị contract; dashboard aggregate/catalog mobile
  contract bổ sung; V5_85 repair nếu DB đã áp 5.85 với checksum cũ.
- **IMPLEMENTATION_PENDING (đã biết, không che giấu):** provider refund tự
  động bank/PayOS (hiện manual có bằng chứng theo duyệt), `expectedVersion`
  category update chưa rõ contract backend nên chưa wiring, category filter
  nạp danh sách productId (cân nhắc projection phân trang nếu chậm ở UAT).

## Điều kiện bàn giao

Không tuyên bố VERIFIED/PRODUCTION_READY khi chưa có bằng chứng thực thi.
Owner chạy `LOCAL_BUILD_UAT.md` tại HEAD thực tế, gửi lại biên bản mục 6;
lỗi build/UAT quay lại vòng sửa–kiểm tra regression, không merge trước UAT.
