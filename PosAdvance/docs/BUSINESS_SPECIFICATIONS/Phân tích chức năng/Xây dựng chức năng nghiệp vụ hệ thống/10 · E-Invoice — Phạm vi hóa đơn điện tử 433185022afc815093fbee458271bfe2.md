# 10 · E-Invoice — Phạm vi hóa đơn điện tử

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Quản lý hóa đơn điện tử đầu ra/đầu vào, trạng thái phát hành, đối soát và sửa sai theo chủ thể và quy định. Tích hợp provider hợp lệ, không tự xây hạ tầng thuế nếu không cần.

## 2. Business Rules

- EIV-BR-01: setup chủ thể, mã số thuế, phương pháp VAT, loại hóa đơn, đăng ký/kết nối provider, ký số nếu cần, cấu hình thời điểm lập/điều kiện pháp lý đã xác minh. Không suy loại hóa đơn từ quy mô SME, payment hoặc Group. Capability tắt không miễn nghĩa vụ.
- EIV-BR-02: hóa đơn máy tính tiền và hóa đơn thông thường có contract/điều kiện riêng. Thời điểm lập theo loại nghiệp vụ và luật hiệu lực, không mặc định lúc bấm thanh toán. Gom nhiều Order chỉ khi pháp luật cho phép, cùng chủ thể/đối tượng/phạm vi, không vượt mốc bắt buộc, chống xuất trùng; không mặc định gom cuối tháng.
- EIV-BR-03: source Order/Stock/Service đã xác minh cung cấp quantity, unit, net/discount, tax snapshot, buyer/seller và recognition evidence. Invoice không tự tính lại master hoặc dùng cost. Validate totals/rounding và tax treatment theo loại hóa đơn; dữ liệu 0%, KCT, KKKNT không đồng nhất. Không tự áp VAT khấu trừ cho phương pháp trực tiếp.
- EIV-BR-04: trạng thái logic draft/ready/submitted/issued/rejected/unknown theo provider và loại hóa đơn; issued chỉ có evidence phù hợp (mã CQT nếu loại cần mã), không fake mã hoặc chữ ký. Phiếu POS mẫu không là hóa đơn. Idempotency theo source/line/obligation, external request ref, provider invoice ref; timeout reconcile trước resend để tránh trùng. Không giữ DB transaction chờ provider.
- EIV-BR-05: lưu XML nguyên bản, PDF thể hiện và evidence qua Document; verify signature/integrity theo loại. QR tra cứu từ thông tin thật; không tự tạo link giả. Accounting dùng evidence theo recognition rule, không ghi revenue lần hai chỉ vì invoice issued.
- EIV-BR-06: hóa đơn đầu vào import từ nguồn được phép (provider/email/file/API nếu thực tế hỗ trợ), xác minh XML/chữ ký/trạng thái và seller theo khả năng; duplicate theo định danh hợp lệ; match phiếu nhập và nghĩa vụ mua, mismatch chờ xử lý. Không tự ghi VAT khấu trừ nếu chưa đủ điều kiện.
- EIV-BR-07: sai sót phân loại theo luật: thông báo nếu đúng trường hợp, điều chỉnh tăng/giảm hoặc thay thế theo quy trình hợp lệ; không tùy ý hủy hoặc xóa hóa đơn gốc. Giữ chain, evidence, reason, buyer agreement nếu bắt buộc, kỳ khai/điều chỉnh theo luật. Không hardcode Mẫu 04/SS cho mọi lỗi.
- EIV-BR-08: authorization và scope trước query/issue/download/correction; không expose provider credentials. Tắt chức năng chặn nếu còn obligation hoặc pending/unknown cần xử lý; lưu lịch sử và correction hợp lệ. Căn cứ pháp lý chưa xác minh hoặc integration chưa ready thì không kích hoạt phát hành production.

## 3. Dữ liệu logic và contract

InvoiceProfile, Invoice/InvoiceLine snapshot, source coverage (source/line/qty/obligation), provider submission/evidence/status, original artifact ref, incoming match evidence, correction chain. Provider adapter public port; Document lưu file, Accounting nhận evidence, Finance cung cấp settlement khi cần, Order/Stock cung cấp source. Không buộc module vật lý riêng nếu boundary hiện hữu phù hợp; không gọi cross repository. API logic setup/draft/validate/submit/reconcile/import/match/correct/query, version/idempotency/authorization.

## 4. Danh sách Use Case

8 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| EIV-01 | [EIV-01 — Setup hóa đơn](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-01%20%E2%80%94%20Setup%20h%C3%B3a%20%C4%91%C6%A1n%20433185022afc8103b3a8e3d7c56be8d2.md) |
| EIV-02 | [EIV-02 — Chuẩn bị hóa đơn đầu ra](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-02%20%E2%80%94%20Chu%E1%BA%A9n%20b%E1%BB%8B%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91%E1%BA%A7u%20ra%20433185022afc81f2ac6ff3994b18f68a.md) |
| EIV-03 | [EIV-03 — Phát hành](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-03%20%E2%80%94%20Ph%C3%A1t%20h%C3%A0nh%20433185022afc812d8b20d83bf695b9a5.md) |
| EIV-04 | [EIV-04 — Đối soát trạng thái](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-04%20%E2%80%94%20%C4%90%E1%BB%91i%20so%C3%A1t%20tr%E1%BA%A1ng%20th%C3%A1i%20433185022afc81009fd5c9b72f7f023a.md) |
| EIV-05 | [EIV-05 — Tiếp nhận đầu vào](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-05%20%E2%80%94%20Ti%E1%BA%BFp%20nh%E1%BA%ADn%20%C4%91%E1%BA%A7u%20v%C3%A0o%20433185022afc81259815fc6c12833dbc.md) |
| EIV-06 | [EIV-06 — Match chứng từ mua](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-06%20%E2%80%94%20Match%20ch%E1%BB%A9ng%20t%E1%BB%AB%20mua%20433185022afc814ab5e3ffad0f268492.md) |
| EIV-07 | [EIV-07 — Sửa sai](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-07%20%E2%80%94%20S%E1%BB%ADa%20sai%20433185022afc815fadbce550678076dc.md) |
| EIV-08 | [EIV-08 — Tra cứu/báo cáo/ngừng chức năng](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-08%20%E2%80%94%20Tra%20c%E1%BB%A9u%20b%C3%A1o%20c%C3%A1o%20ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81a18508f0e36d3c8b54.md) |

## 5. Nguồn và giới hạn

Tư liệu Owner về NĐ 70/2025, hóa đơn máy tính tiền, 04/SS-HĐĐT, provider T-VAN, Điều 17 Luật Kế toán; chưa kiểm chứng đầy đủ điều khoản và văn bản hiện hành. Cần ma trận pháp lý và provider contract thật trước triển khai production; không chọn nhà cung cấp hoặc giả API. Thiết kế được ủy quyền, chưa xác minh source/build/test; Antigravity tìm integration hiện hữu trước khi CREATE.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Giữ nguyên cả hai phần nghiên cứu hóa đơn (luồng đầu ra/đầu vào và phân tích chuyên sâu). Các điều kiện lập, gom đơn, ký số, cấp mã, thời điểm, 04/SS-HĐĐT, thay thế/điều chỉnh và kết nối T-VAN cần đối chiếu văn bản áp dụng; không coi tên nhà cung cấp hay hình thức tích hợp là lựa chọn đã chốt.

</aside>

### E-Invoice — Toàn văn nghiên cứu hóa đơn điện tử

====> Về hóa đơn sẽ có các quy định nắm bắt sau chuẩn về thuế

1\. Luồng 1: Lập & Phát hành Hóa đơn Đầu ra (Sales E-Invoice)

A. Hóa đơn khởi tạo từ máy tính tiền (CHo b2c retail F&B cửa hàng)

Tự động hóa tại pos:

khi đơn hàng hoàn tất thanh tóan tại màn hình POS, hệ thống tự sinh sữ liệu hóa đơn điện tử có mã của cơ quan thuế khởi tạo từ máy tính tiền

THời điểm lập ngay tại thời điểm kết thúc giao dịch bán hàng

In biên bóc tách thuế GTGT và mã QR tra cứu hóa đơn điện tử ngay trên phiếu tính tiền cho khách hàng

B. Hóa đơn điện tử thông thường

Lập từ Đơn hàng/ hợp đồng: cho phép chọn 1 hoặc nhiều đơn hàng để gom lại lập thành 1 hóa đơn GTGT

THời điểm lập: Căn cứ quy định thuế là thời điểm chuyển giao quyền sỡ hữu/ sử dụng hàng hóa hoặc thời điểm hoàn thành cung cấp dịch vụ

Tự động bóc tách thuế GTGT: lấy đúng cấu hành VAT_rate % 5% 8% 10% KCT KKKNT của từng SKU đã khia báo ở phân hệ 1 để thể hiện chi tiết từng dòng thuế suất trên hóa đơn

### 2\. Luồng 2: Tiếp nhận & Ghi nhận Hóa đơn Đầu vào (Purchase E-Invoice Ingestion)

Một sai sót phổ biến của các phần mềm SME là chỉ tập trung vào bán ra mà bỏ quên khâu quản lý hóa đơn mua vào.

- **Tự động đồng bộ dữ liệu từ Tổng cục Thuế (TCT)**: Kết nối API với hệ thống HĐĐT của TCT hoặc qua email tiếp nhận để tải file **XML nguyên bản** và **PDF** của hóa đơn mua hàng.
- **Tự động kiểm tra tính hợp lệ (Invoice Validation Engine)**:
    - Kiểm tra tính toàn vẹn của chữ ký số nhà cung cấp.
    - Kiểm tra trạng thái hoạt động của Doanh nghiệp bán (tránh hóa đơn từ doanh nghiệp bỏ trốn/ngừng hoạt động).
- **Tự động đối soát với Phiếu Nhập Kho (Mẫu 01-VT)**:
    - Đọc dữ liệu chi tiết từng dòng SKU trên hóa đơn đầu vào, tự động gợi ý ghép nối (mapping) với **Phiếu nhập kho** tương ứng[4].
    - Sinh bút toán kế toán ghi nhận nợ phải trả nhà cung cấp: **Nợ TK 152/156/242/642** \- **Nợ TK 1331** (Thuế GTGT khấu trừ) - **Có TK 331**

### 3\. Quy trình Xử lý Sai sót & Điều chỉnh / Thay thế Hóa đơn

Căn cứ quy định về chứng từ điện tử, hóa đơn điện tử đã cấp mã hoặc đã gửi người mua **tuyệt đối không được xóa bỏ hay đè dữ liệu**[7][8].

Hệ thống cần cung cấp workflow xử lý sai sót theo đúng luật Thuế:

1. **Trường hợp Sai thông tin không làm thay đổi tiền/thuế** (sai địa chỉ, tên công ty người mua): Hệ thống sinh **Thông báo sai sót (Mẫu 04/SS-HĐĐT)** gửi cơ quan thuế, không cần lập hóa đơn điều chỉnh.
2. **Trường hợp Sai số lượng, đơn giá, tiền thuế, tiền hàng**:
    - **Hóa đơn Điều chỉnh (Tăng/Giảm)**: Lập hóa đơn điều chỉnh ghi rõ *"Điều chỉnh tăng/giảm số lượng/tiền hàng cho hóa đơn số... ngày..."*. Hệ thống tự động đẩy bút toán kế toán điều chỉnh Doanh thu (TK 511) và Thuế (TK 3331).
    - **Hóa đơn Thay thế**: Lập hóa đơn mới thay thế cho hóa đơn bị sai sót, hóa đơn cũ chuyển trạng thái `HỦY/THAY THẾ`.

4\. Kiến trúc Tích hợp với Modular Document & Modular Accounting

│ Đơn hàng / Đơn nhập kho │

▼

│ PHÂN HỆ HÓA ĐƠN ĐIỆN TỬ (INVOICE) │

(Tạo XML, Ký số, Cấp mã CQT, Xuất PDF)

└──────┬──────────────────────────┬──────┘

▼                          ▼

│ MODULAR DOCUMENT │                          │ MODULAR ACCOUNTING │

│ - Lưu File XML/PDF gốc │                    │ - Sổ Nhật ký bán hàng (S35) │

│ - Mã hóa băm Hash SHA-256 │                 │ - Bảng kê Thuế GTGT Ra/Vào │

│ - Khóa vẹn toàn chống sửa │                 │ - Bút toán TK 511/3331/133 │ └──────────────────────────────┘              └──────────────────────────────┘

- **Về phía Modular Document**: Lưu giữ toàn bộ file dữ liệu XML hóa đơn điện tử dạng nguyên bản. Áp dụng cơ chế mã hóa băm Hash (SHA-256) đảm bảo tính vẹn toàn, không bị can thiệp trái phép theo Điều 17 Luật Kế toán[7][8].
- **Về phía Modular Accounting**: Căn cứ dữ liệu Hóa đơn đã phát hành/tiếp nhận để tự động lập **Sổ Nhật ký bán hàng (Mẫu S03a4-DN)**[9], **Bảng kê Thuế GTGT đầu ra/đầu vào**, và ghi sổ Nhật ký chung/Sổ Cái

Phân tích và mổ xẻ chi tiết phân hệ **Lập và Quản lý Hóa đơn Điện tử (E-Invoice Module)** — mắt xích quan trọng giúp kết nối toàn bộ luồng bán hàng tại cửa hàng, luân chuyển kho với bộ máy hạch toán kế toán và nghĩa vụ nộp thuế của doanh nghiệp vừa và nhỏ (SME):

### 📜 I. Căn cứ Pháp lý & Nguyên tắc cốt lõi của Hóa đơn Điện tử

1. **Bản chất Kế toán & Thuế của Hóa đơn**:
    - Hóa đơn là chứng từ kế toán do tổ chức, cá nhân bán hàng, cung cấp dịch vụ lập để ghi nhận thông tin bán hàng và cung cấp dịch vụ theo quy định.
    - Cơ sở kinh doanh nộp thuế GTGT theo phương pháp khấu trừ phải sử dụng **Hóa đơn giá trị gia tăng**; cơ sở kinh doanh theo phương pháp trực tiếp phải sử dụng **Hóa đơn bán hàng**.
2. **Tiêu chuẩn Chứng từ Điện tử**:
    - Hóa đơn điện tử phải bảo đảm tính bảo mật, tính vẹn toàn của dữ liệu, được mã hóa mà không bị thay đổi trong quá trình truyền nhận và phải được quản lý, lưu trữ ở dạng dữ liệu nguyên bản.
    - Mọi nghiệp vụ kinh tế, tài chính phát sinh phải lập chứng từ/hóa đơn một lần cho mỗi nghiệp vụ.

---

### ⚙️ II. Logic Triển khai Chức năng "Lập Hóa đơn Điện tử"

#### 1. Các Hình thức & Luồng Phát hành Hóa đơn trên Phần mềm

Hệ thống cần thiết kế 2 cơ chế xuất hóa đơn linh hoạt tùy thuộc mô hình bán hàng của SME:

- **Xuất Hóa đơn Điện tử khởi tạo từ Máy tính tiền (dành cho POS / Bán lẻ / F&B)**:
    - **Thời điểm phát hành**: Tự động phát hành ngay tại quầy POS khi nhân viên bấm "Thanh toán".
    - **Cơ chế**: Kết nối API nhận mã của cơ quan thuế (CQT) theo thời gian thực (Real-time). Biên lai POS in ra chứa mã QR và mã CQT để khách hàng tra cứu ngay.
- **Xuất Hóa đơn Điện tử thông thường (dành cho B2B / Bán buôn / Đơn hàng lớn)**:
    - **Xuất theo từng đơn hàng (Order-based)**: Lập lẻ ngay từ Đơn hàng hoặc Phiếu xuất kho.
    - **Gom đơn hàng (Multi-order Aggregation)**: Cho phép kế toán tích chọn nhiều Đơn hàng/Phiếu xuất kho trong kỳ của cùng một khách hàng để gom xuất chung 1 Hóa đơn GTGT cuối ngày hoặc cuối tháng.

#### 2. Tự động hóa Bóc tách Chi tiết Hóa đơn (Invoice Line Items Engine)

- **Thuế suất GTGT (`VAT_Rate`)**: Thừa hưởng chính xác cấu hình `VAT_Rate` (`0%`, `5%`, `8%`, `10%`, `KCT`, `KKKNT`) của từng SKU đã thiết lập tại **Phân hệ 1 (Danh mục & Sản phẩm)**.
- **Công thức bóc tách từng dòng hóa đơn**:
    - \\(\text{Tiền hàng trước thuế} = \frac{\text{Thành tiền}}{1 + \text{VAT\_Rate}}\\)
    - \\(\text{Tiền thuế GTGT} = \text{Thành tiền} - \text{Tiền hàng trước thuế}\\)
- **Thể hiện Khuyến mại / Giảm giá trên Hóa đơn**:
    - *Giảm giá dòng*: Thể hiện số tiền chiết khấu trực tiếp trên từng dòng sản phẩm.
    - *Giảm giá tổng đơn*: Tự động phân bổ đều số tiền chiết khấu vào giá trị trước thuế của từng mặt hàng để tính đúng tiền thuế GTGT theo quy định.

#### 3. Luồng Ký số & Truyền nhận dữ liệu Thuế

- **Ký số tự động (Digital Signature)**: Tích hợp Chữ ký số doanh nghiệp (dạng **HSM / Remote Signing** để tự động ký ngầm trên server POS, hoặc **USB Token** cho kế toán ký tay trên máy tính).
- **Cấp mã Cơ quan Thuế**: Tự động gửi gói dữ liệu XML Hóa đơn đã ký số tới hệ thống của Cơ quan Thuế và nhận về **Mã của Cơ quan Thuế** (đối với hóa đơn có mã) trước khi trả file PDF/XML hóa đơn cho người mua.

---

### 🔄 III. Xử lý Sai sót, Điều chỉnh & Thay thế Hóa đơn

Căn cứ tính vẹn toàn của chứng từ điện tử (Điều 17 Luật Kế toán), hóa đơn đã phát hành **tuyệt đối không được phép xóa (DELETE) hoặc sửa đè đập dữ liệu**. Phần mềm phải thiết kế đúng 3 quy trình xử lý sai sót chuẩn pháp lý:

1. **Gửi Thông báo Sai sót (Mẫu 04/SS-HĐĐT)**:
    - Áp dụng khi sai sót thông tin không làm thay đổi số tiền hay thuế suất (ví dụ: sai địa chỉ, tên công ty người mua).
    - Hệ thống đẩy Mẫu 04/SS-HĐĐT lên CQT và giữ nguyên hóa đơn gốc.
2. **Lập Hóa đơn Điều chỉnh (Tăng / Giảm)**:
    - Áp dụng khi sai sót về số lượng, đơn giá, tiền thuế GTGT.
    - Hệ thống sinh Hóa đơn điều chỉnh ghi rõ *"Điều chỉnh [tăng/giảm] cho Hóa đơn số... ngày..."*.
    - **Đẩy bút toán kế toán tự động**: Tự động sinh bút toán điều chỉnh tăng/giảm Doanh thu (TK 511) và Thuế GTGT đầu ra (TK 3331) sang phân hệ Kế toán.
3. **Lập Hóa đơn Thay thế**:
    - Áp dụng khi người mua yêu cầu hủy hóa đơn cũ bị sai sót toàn bộ để xuất hóa đơn mới.
    - Hóa đơn gốc chuyển trạng thái `BỊ THAY THẾ / HỦY`. Hóa đơn mới ghi rõ *"Thay thế cho Hóa đơn số... ngày..."*.

---

### 🔗 IV. Tích hợp Chặt chẽ với Modular Document & Modular Accounting

```
   [Tạo Hóa Đơn Điện Tử (E-Invoice)]
             │
             ├───► [MODULAR DOCUMENT]
             │      ├── Lưu file gốc XML & PDF hóa đơn
             │      ├── Mã hóa băm Hash SHA-256 (Khóa vẹn toàn)
             │      └── Gắn mã QR & Timestamp tra cứu
             │
             └───► [MODULAR ACCOUNTING]
                    ├── Tự động ghi Sổ Nhật ký bán hàng (Mẫu S03a4-DN)
                    ├── Trích xuất Bảng kê Thuế GTGT đầu ra (phân loại 5%, 8%, 10%)
                    └── Tự động ghi sổ: Nợ TK 111/112/131 - Có TK 511 - Có TK 3331
```

- **Về phía Modular Document**: Lưu giữ toàn bộ file dữ liệu XML gốc của hóa đơn điện tử. Mỗi hóa đơn sau khi ký số và nhận mã CQT sẽ được tính toán một chuỗi mã băm **Hash (SHA-256)** để khóa cứng dữ liệu, ngăn chặn mọi can thiệp trực tiếp vào cơ sở dữ liệu.
- **Về phía Modular Accounting**: Ngay khi hóa đơn hợp lệ được phát hành, hệ thống tự động trích xuất số liệu ghi vào **Sổ Nhật ký bán hàng (Mẫu S03a4-DN)**, đẩy vào **Bảng kê Thuế GTGT đầu ra**, và hạch toán Nợ TK 111/112/131 - Có TK 511, Có TK 3331.

---

### 💡 V. Đề xuất Kiến trúc Tích hợp (Gate API kết nối Nhà cung cấp HĐĐT / T-VAN)

Đối với sản phẩm phần mềm dành cho SME, giải pháp tối ưu nhất là **Xây dựng Gate API kết nối với các Đơn vị cung cấp giải pháp Hóa đơn Điện tử / T-VAN lớn** (như MISA meInvoice, VNPT Invoice, Viettel S-Invoice, EasyInvoice, BKAV...):

- **Lợi ích**: Doanh nghiệp của bạn không phải tốn nguồn lực duy trì hạ tầng ký số riêng, đường truyền mã hóa CQT phức tạp hay phải xin cấp phép T-VAN với Tổng cục Thuế.
- **Luồng vận hành**: Phần mềm của bạn quản lý toàn bộ Đơn hàng, Giá bán, Kho, Khuyến mại và Kế toán. Khi bấm xuất hóa đơn, hệ thống gửi dữ liệu JSON qua **Gate API** của đối tác HĐĐT để ký số, lấy mã CQT và nhận file XML/PDF trả về lưu trữ vào **Modular Document**.

[EIV-01 — Setup hóa đơn](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-01%20%E2%80%94%20Setup%20h%C3%B3a%20%C4%91%C6%A1n%20433185022afc8103b3a8e3d7c56be8d2.md)

[EIV-02 — Chuẩn bị hóa đơn đầu ra](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-02%20%E2%80%94%20Chu%E1%BA%A9n%20b%E1%BB%8B%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91%E1%BA%A7u%20ra%20433185022afc81f2ac6ff3994b18f68a.md)

[EIV-03 — Phát hành](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-03%20%E2%80%94%20Ph%C3%A1t%20h%C3%A0nh%20433185022afc812d8b20d83bf695b9a5.md)

[EIV-04 — Đối soát trạng thái](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-04%20%E2%80%94%20%C4%90%E1%BB%91i%20so%C3%A1t%20tr%E1%BA%A1ng%20th%C3%A1i%20433185022afc81009fd5c9b72f7f023a.md)

[EIV-05 — Tiếp nhận đầu vào](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-05%20%E2%80%94%20Ti%E1%BA%BFp%20nh%E1%BA%ADn%20%C4%91%E1%BA%A7u%20v%C3%A0o%20433185022afc81259815fc6c12833dbc.md)

[EIV-06 — Match chứng từ mua](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-06%20%E2%80%94%20Match%20ch%E1%BB%A9ng%20t%E1%BB%AB%20mua%20433185022afc814ab5e3ffad0f268492.md)

[EIV-07 — Sửa sai](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-07%20%E2%80%94%20S%E1%BB%ADa%20sai%20433185022afc815fadbce550678076dc.md)

[EIV-08 — Tra cứu/báo cáo/ngừng chức năng](10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD/EIV-08%20%E2%80%94%20Tra%20c%E1%BB%A9u%20b%C3%A1o%20c%C3%A1o%20ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81a18508f0e36d3c8b54.md)