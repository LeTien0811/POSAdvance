# 08 · Modular Accounting & Tax

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Accounting chuyển nghiệp vụ có chứng cứ thành Journal, sổ sách và báo cáo; Tax quản lý quy tắc thuế theo chủ thể, thời gian và giao dịch. Simple không bắt mở toàn bộ kế toán; Advanced đáp ứng chế độ áp dụng, không dùng Capability để miễn nghĩa vụ.

## 2. Business Rules

- ACC-BR-01: xác định chủ thể pháp lý/kế toán, mã số thuế, chế độ, phương pháp VAT, kỳ kế toán/kỳ khai và currency theo hồ sơ thực tế; không suy Group/Merchant là taxpayer hoặc SME mặc định khai quý. Group tuân rule hệ thống, cấp dưới không override. Setup chỉ READY khi đủ dữ liệu và rule pháp lý đã xác minh.
- TAX-BR-01: System quản lý danh mục phân loại thuế và rule version có căn cứ văn bản, hiệu lực, đối tượng/ngoại lệ. Người quản trị chọn VAT_Rate hợp lệ khi tạo Product, không nhập tự do. Phân biệt 0%, không chịu thuế, không phải kê khai/nộp và phương pháp trực tiếp; không đồng nhất các trường hợp. Mức 8% có điều kiện/thời hạn, không mặc định mọi hàng. Không hardcode danh mục pháp lý chưa kiểm chứng.
- TAX-BR-02: giá Product nhập trước VAT. Với giao dịch đủ điều kiện phương pháp tính theo thuế suất trên giá chưa thuế: tax = taxableNet × rate; gross = net + tax. Khi cần bóc tách giá gồm VAT: net = gross/(1+rate), tax = gross−net. Ví dụ minh họa 100.000 × 8%=8.000, gross108.000, không khẳng định mặt hàng được hưởng 8%. Phương pháp trực tiếp, hàng không chịu thuế và ưu đãi xử lý rule riêng; không áp công thức khấu trừ đại trà. Backend authoritative, BigDecimal, rounding và phân bổ residual nhất quán.
- TAX-BR-03: giữ tax classification, rule version, effective date, taxable base, rate/amount và nguồn snapshot theo giao dịch; thay rule không tính lại lịch sử. Hết hiệu lực cần lựa chọn hợp lệ khi áp dụng, không đoán rate thay user. Accounting và Invoice dùng cùng evidence; tax recognition/invoice timing không mặc định payment.
- ACC-BR-02: COA theo chế độ áp dụng, versioned mapping theo loại nghiệp vụ, purpose, tax treatment; không hardcode TK 152/153/155/156, 111/112/131/331/133/3331/511/521/632/641/3387 cho mọi chủ thể. Mã trong tư liệu là ứng viên nghiên cứu. Mapping thiếu chặn posting bắt buộc, nêu lỗi; không ghi tài khoản giả.
- ACC-BR-03: recognition theo bản chất và mốc nghiệp vụ xác minh: bán/giao dịch vụ, mua/nhận, thanh toán, giá vốn, công nợ, khuyến mại, return; không ghi doanh thu chỉ vì payment hoặc invoice thành công. Một nghiệp vụ nguồn có key/idempotency và posting purpose; retry không ghi trùng. Journal cân Nợ=Có theo currency, posted bất biến, correction/reversal có tham chiếu và kỳ hợp lệ.
- ACC-BR-04: hàng hóa/NVL/thành phẩm/CCDC là mục đích tài sản, không Category. Chuyển mục đích bằng chứng từ và mapping, không đổi lịch sử. Vật tư đưa vào chế biến không tự thành thành phẩm nếu chưa có sản xuất hoàn thành.
- ACC-BR-05: quà tặng độc lập, quà kèm điều kiện và điểm thưởng có treatment riêng theo chế độ xác minh. Phân bổ doanh thu/cost theo căn cứ hợp lệ, không tự coi giá niêm yết 0 là doanh thu 0 hoặc dùng tỷ lệ điểm thưởng như fair value mặc định. Giữ tổng phân bổ và residual. Ví dụ 100.000 trả cho A giá100.000/B giá50.000, tỷ trọng 2:1 cho 66.667/33.333 chỉ là minh họa phân bổ trước thuế nếu rule phù hợp, không mặc nhiên bút toán hợp pháp.
- ACC-BR-06: Period OPEN/CLOSING/LOCKED logic; xác định phạm vi chủ thể, mốc thời gian, timezone. Closing kiểm tra completeness, đối soát nguồn, inventory valuation, journal balance, pending obligation và tax/invoice discrepancies; recheck khi khóa; không ghi đè kỳ khóa. Sai sót dùng điều chỉnh/hồi tố theo quy định thực tế, không mặc định luôn vào kỳ hiện tại hoặc mở lại tùy ý.
- ACC-BR-07: reporting tổng hợp từ posted evidence và snapshot, phân biệt draft/pending, số dư đầu/phát sinh/cuối, tiền thu, doanh thu, thuế, giá vốn, công nợ; scope theo chủ thể và quyền. Báo cáo quản trị khác báo cáo pháp định. Mẫu biểu, điều kiện khấu trừ và hạn nộp phải xác minh nguồn chính thức trước phát hành.
- ACC-BR-08: không tự tạo bút toán từ lịch sử thiếu bằng chứng khi bật kế toán; opening balance được nhập/đối soát/phê duyệt, dữ liệu lịch sử ngoài phạm vi giữ nguyên. Tắt chức năng không bỏ nghĩa vụ hoặc khóa sổ giả.

## 3. Dữ liệu logic và quan hệ

TaxRule/TaxClassification/version/effective interval, TaxpayerProfile; AccountingProfile/COA/AccountMapping/Period; JournalEntry/JournalLine/sourceRef/postingPurpose, balance/report projection. Tái sử dụng Policy/Tax/Accounting nếu phù hợp; không engine tổng quát mới. Order, Stock/Inventory, Finance, Invoice cung cấp chứng cứ qua contract; Accounting không sửa source, Document lưu hồ sơ; Reporting chỉ đọc. Contract logic setup, resolveTax, validate/post/reverse, close/reconcile/report. Không chốt schema hoặc tên API. Tax resolution tách eligibility do user xác nhận và rule hệ thống; không tự suy VAT từ Category.

## 4. Danh sách Use Case

11 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| TAX-01 | [TAX-01 — Quản trị danh mục thuế](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/TAX-01%20%E2%80%94%20Qu%E1%BA%A3n%20tr%E1%BB%8B%20danh%20m%E1%BB%A5c%20thu%E1%BA%BF%20433185022afc81be928ad27642b8e38d.md) |
| TAX-02 | [TAX-02 — Phân giải thuế giao dịch](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/TAX-02%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20thu%E1%BA%BF%20giao%20d%E1%BB%8Bch%20433185022afc8167bf9dee27c616d092.md) |
| ACC-01 | [ACC-01 — Setup kế toán và số dư đầu](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-01%20%E2%80%94%20Setup%20k%E1%BA%BF%20to%C3%A1n%20v%C3%A0%20s%E1%BB%91%20d%C6%B0%20%C4%91%E1%BA%A7u%20433185022afc8105ac7acf23149269cb.md) |
| ACC-02 | [ACC-02 — Ghi nhận nghiệp vụ](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-02%20%E2%80%94%20Ghi%20nh%E1%BA%ADn%20nghi%E1%BB%87p%20v%E1%BB%A5%20433185022afc8138b29afc9044fbc38f.md) |
| ACC-03 | [ACC-03 — Giá vốn và tài sản](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-03%20%E2%80%94%20Gi%C3%A1%20v%E1%BB%91n%20v%C3%A0%20t%C3%A0i%20s%E1%BA%A3n%20433185022afc8172a231fb3eacdee93e.md) |
| ACC-04 | [ACC-04 — Khuyến mại/điểm thưởng](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-04%20%E2%80%94%20Khuy%E1%BA%BFn%20m%E1%BA%A1i%20%C4%91i%E1%BB%83m%20th%C6%B0%E1%BB%9Fng%20433185022afc81478e61d7c8854e4960.md) |
| ACC-05 | [ACC-05 — Công nợ/tiền và đối soát](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-05%20%E2%80%94%20C%C3%B4ng%20n%E1%BB%A3%20ti%E1%BB%81n%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81748165c24945df757f.md) |
| ACC-06 | [ACC-06 — Khóa kỳ](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-06%20%E2%80%94%20Kh%C3%B3a%20k%E1%BB%B3%20433185022afc81ed9a9cf8e95fdcd197.md) |
| ACC-07 | [ACC-07 — Điều chỉnh sai sót](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-07%20%E2%80%94%20%C4%90i%E1%BB%81u%20ch%E1%BB%89nh%20sai%20s%C3%B3t%20433185022afc817c973fdf243a5091e3.md) |
| ACC-08 | [ACC-08 — Sổ và báo cáo thuế](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-08%20%E2%80%94%20S%E1%BB%95%20v%C3%A0%20b%C3%A1o%20c%C3%A1o%20thu%E1%BA%BF%20433185022afc81acb392f0acd6648127.md) |
| ACC-09 | [ACC-09 — Ngừng chức năng](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-09%20%E2%80%94%20Ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81d39d5ed344329937cd.md) |

## 5. Nguồn pháp lý và giới hạn

Tư liệu Owner (TT99/2025/TT-BTC, Luật VAT 48/2024/QH15, các văn bản sửa đổi, mẫu sổ) là yêu cầu nghiên cứu, chưa được xác minh đầy đủ điều khoản, chế độ, hiệu lực. Legal verification là điều kiện trước kích hoạt rule pháp định/production: lập ma trận văn bản–điều khoản–đối tượng–hiệu lực–rule–test, link nguồn chính thức. Không coi mã tài khoản/mẫu biểu trong tư liệu là mặc định. Thiết kế logic theo ủy quyền; Antigravity đối chiếu Policy/Tax/Journal/Period/Reporting, chưa xác minh source/build/test.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Giữ toàn văn P5 và phần Accounting, kèm các đoạn hạch toán của P1–P4 và E-Invoice để tiện đọc tại chỗ. Các tài khoản, biểu mẫu, kỳ kê khai, khóa sổ, điều kiện khấu trừ, thời điểm ghi nhận và bút toán chỉ là tư liệu cần kiểm chứng theo đối tượng/chế độ/hiệu lực. Câu kết luận hệ thống đã hoàn chỉnh thuộc nguyên văn nguồn, không phải xác nhận triển khai.

</aside>

### P5 — Tổng hợp dữ liệu & báo cáo thuế; Modular Accounting (toàn văn)

==> 5\. Tổng hợp Dữ liệu & Báo cáo Thuế chuẩn

=====> Yêu cầu về THuế:

Để hỗ trợ kế toán khai báo thuế chuẩn xác, phần mềm cần có chức năng tự động tổng hợp dữ liệu giao dịch thành các báo cáo và sổ kế toán:

1. **Bảng kê Thuế GTGT đầu ra & mua vào**: Tự động trích xuất danh sách hóa đơn điện tử bán ra (phân loại theo dòng thuế suất 5%, 8%, 10%) và hóa đơn mua vào để đối soát với Tờ khai thuế GTGT định kỳ[7][9].
2. **Sổ chi tiết Bán hàng (Mẫu S35-DN)**: Tổng hợp Doanh thu gộp, các khoản Giảm trừ doanh thu (TK 521: Chiết khấu thương mại, Giảm giá hàng bán[24]), Doanh thu thuần và Giá vốn hàng bán tương ứng[25].
3. **Bảng tổng hợp Nhập - Xuất - Tồn kho (Mẫu S04b8-DN / S11-DN)** và **Sổ chi tiết vật liệu, sản phẩm, hàng hóa (Mẫu S10-DN)**: Phản ánh chính xác số dư đầu kỳ, phát sinh nhập/xuất trong kỳ và dư cuối kỳ theo từng kho/cửa hàng[17].
4. **Thẻ kho (Sổ kho - Mẫu S12-DN)**: Theo dõi biến động số lượng xuất/nhập/tồn theo từng lần phát sinh chứng từ[29][30].

===> Phân tích chi tiết và phương án:

Phân hệ này đóng vai trò là **"cầu nối"** giữa hoạt động bán hàng thực tế tại cửa hàng với cơ quan Thuế và Báo cáo tài chính doanh nghiệp.

a. Bảng kê Thuế GTGT Đầu ra & Đầu vào

- **Bảng kê Thuế GTGT Đầu ra**: Tự động gom toàn bộ Hóa đơn điện tử bán ra trong tháng/quý, phân loại chi tiết theo từng dòng thuế suất (`5%`, `8%`, `10%`, `0%`, `Không chịu thuế`) để kế toán đối soát trực tiếp với Tờ khai thuế GTGT định kỳ.
- **Bảng kê Thuế GTGT Đầu vào**: Tổng hợp hóa đơn mua hàng, chi phí vận chuyển, vật tư mua ngoài có đủ điều kiện khấu trừ thuế GTGT[13].

b. Sổ chi tiết Bán hàng (Mẫu S35-DN) & Hạch toán Giảm trừ Doanh thu

. Kết cấu sổ: Tự động tổng hợp dữ liệu theo luồng:

Doanh thu thuần (TK 511)} = Doanh thu gộp - Các khoản giảm trừ (TK 521)

. Tài khoản 521 (Các khoản giảm trừ doanh thu): Hệ thống ghi nhận chi tiết các khoản chiết khấu thương mại, giảm giá hàng bán, hoặc hàng bán bị trả lại phát sinh trong kỳ. Cuối kỳ, hệ thống tự động chạy bút toán kết chuyển 100% số dư TK 521 sang TK 511 để xác định Doanh thu thuần.

. Ghi nhận Giá vốn tương ứng (TK 632): Đồng thời trích xuất toàn bộ giá vốn hàng bán tương ứng với các đơn hàng đã tiêu thụ trong kỳ để tính Lợi nhuận gộp.

c. Sổ chi tiết Kho & Bảng tổng hợp Nhập - Xuất - Tồn

- **Bảng tổng hợp Nhập - Xuất - Tồn kho (Mẫu S04b8-DN / S11-DN)**: Phản ánh chi tiết theo từng SKU: *Số dư đầu kỳ + Phát sinh Nhập trong kỳ - Phát sinh Xuất trong kỳ = Số dư cuối kỳ* (cả về số lượng và giá trị tiền)[16][17].
- **Sổ chi tiết vật liệu, sản phẩm, hàng hóa (Mẫu S10-DN)** & **Thẻ kho (Mẫu S12-DN / Mẫu S02-BH)**: Phản ánh biến động tăng/giảm chi tiết theo từng lần phát sinh chứng từ nhập xuất kho[18][19].
1. Gợi ý Triển khai Kỹ thuật & Bảo đảm Tính Hợp pháp (Technical Implementation)

a. Tiêu chuẩn Chứng từ Điện tử (Căn cứ Điều 17 Luật Kế toán)

Để dữ liệu xuất/nhập kho và hóa đơn từ phần mềm của bạn được cơ quan Thuế và Kiểm toán chấp nhận là chứng từ hợp lệ:

.Thể hiện đầy đủ nội dung chủ yếu: Mọi chứng từ điện tử khởi tạo phải chứa đủ thông tin: Tên/Số hiệu chứng từ, Ngày lập, Tên/Địa chỉ bên lập, Nội dung nghiệp vụ, Số lượng/Đơn giá/Thành tiền bằng số và bằng chữ, Chữ ký điện tử hoặc định danh người lập.

.Tính vẹn toàn và bảo mật dữ liệu (Data Integrity): Dữ liệu chứng từ điện tử phải được mã hóa, bảo đảm không bị thay đổi trong quá trình truyền nhận và lưu trữ.

.Giải pháp kỹ thuật: Sử dụng cơ chế mã hóa Hash SHA-256 / Digital Signature cho từng chứng từ. Khi một phiếu nhập/xuất đã duyệt, mọi thao tác sửa đổi trực tiếp vào Database sẽ làm sai lệch mã Hash và bị hệ thống cảnh báo vi phạm tính vẹn toàn.

b. Kiến trúc Cơ chế "Khóa sổ Kỳ Kế toán" (Period Lock Engine)

.Bản chất pháp lý: Báo cáo tài chính và báo cáo thuế phải được lập căn cứ trên số liệu sau khi đã khóa sổ kế toán.

.Logic thiết kế phần mềm:

Cho phép Kế toán trưởng thực hiện thao tác "Khóa sổ" theo tháng hoặc theo quý (sau khi đã chốt dữ liệu nộp Tờ khai Thuế).

Khi kỳ kế toán đã rơi vào trạng thái LOCKED:

Chặn tuyệt đối (Block Hard-stop) mọi thao tác Thêm, Sửa, Xóa chứng từ kho, đơn hàng, hóa đơn có ngày phát sinh nằm trong kỳ đã khóa.

Nếu phát sinh sai sót của kỳ cũ, hệ thống bắt buộc người dùng phải ghi nhận Bút toán điều chỉnh/Sai sót vào kỳ kế toán hiện tại (Kỳ chưa khóa) chứ không được sửa đè vào dữ liệu quá khứ.

Tổng kết toàn bộ 5 Phân hệ: Hệ thống của bạn hiện đã được thiết kế hoàn chỉnh từ khâu Khai báo sản phẩm (P1) Định giá (P2) Khuyến mại (P3) Quản lý kho theo Lô (P4) Tổng hợp báo cáo Thuế & Khóa sổ (P5).

Ý tưởng tách riêng 2 phân hệ **Modular Accounting** và **Modular Document** của bạn rất chuẩn xác về mặt kiến trúc phần mềm (Software Architecture). Việc này giúp bóc tách rõ ràng giữa **Engine lưu trữ & quản lý tính vẹn toàn của chứng từ gốc (Document Engine)** với **Engine hạch toán, tính toán và tổng hợp số liệu kế toán - thuế (Accounting & Tax Engine)**.

---

### 🏛️ 1. Phân hệ Modular Accounting (Kế toán & Thuế)

Phân hệ này đóng vai trò là "bộ não" tính toán, nhận dữ liệu giao dịch từ POS/Kho và quy đổi thành các bút toán kế toán chuẩn quy định.

#### a. Khai báo & Cấu hình Hệ thống Tài khoản Kế toán - Thuế (Chart of Accounts - COA)

- **Quản lý Hệ thống Tài khoản chuẩn**: Cấu hình bảng tài khoản kế toán theo Phụ lục II ban hành kèm Thông tư 99/2025/TT-BTC.
- **Mapping Tài khoản tự động (Account Mapping Engine)**: Cho phép cấu hình luồng định khoản ngầm cho từng nghiệp vụ bán hàng, mua hàng, khuyến mại mà người dùng POS không cần biết nghiệp vụ kế toán:
    - *Bán hàng*: Tự động định khoản **Nợ TK 111/112/131** - **Có TK 511** (Doanh thu chưa thuế) - **Có TK 3331** (Thuế GTGT đầu ra).
    - *Giá vốn*: **Nợ TK 632** - **Có TK 156** (hoặc TK 155).
    - *Khuyến mại mua A tặng B*: Tự động phân bổ doanh thu vào **TK 511** cho cả 2 sản phẩm và đẩy giá trị quà tặng vào **TK 632**.
    - *Tích điểm thưởng*: Tự động treo phần doanh thu ưu đãi tương lai vào **TK 3387** (Doanh thu chưa thực hiện).

#### b. Engine Xác định Kỳ Thuế & Kỳ Kế toán (Tax & Accounting Period Engine)

- **Cấu hình Kỳ**: Cho phép khai báo kỳ tính thuế (thời gian theo **Tháng** đối với doanh nghiệp lớn hoặc **Quý** đối với SME) và Kỳ kế toán năm.
- **Trạng thái Kỳ kế toán (Period Status)**:
    - `OPEN` (Đang mở): Phát sinh giao dịch hàng ngày.
    - `CLOSING` (Đang đối soát): Kế toán rà soát số liệu cuối tháng/quý.
    - `LOCKED` (Đã khóa sổ): Sau khi đã nộp Tờ khai thuế GTGT/TNDN, kỳ kế toán được chuyển sang trạng thái khóa cứng để ngăn chặn mọi tác động sửa đổi dữ liệu.

#### c. Engine Tổng hợp Dữ liệu & Render Báo cáo Thuế chuẩn

- **Tự động gom số liệu**: Trích xuất dữ liệu từ các chứng từ đã phát sinh trong kỳ để sinh ra các sổ kế toán và bảng kê thuế:
    - *Bảng kê Thuế GTGT đầu ra/đầu vào* (phân loại theo dòng thuế suất 5%, 8%, 10%).
    - *Sổ Nhật ký bán hàng (Mẫu S03a4-DN / S35-DN)*.
    - *Sổ Cái các tài khoản (Mẫu S03b-DN)*.
    - *Bảng tổng hợp Nhập - Xuất - Tồn kho (Mẫu S04b8-DN)*.

---

### Trích P1 — Hạch toán loại tài sản

=====> Giải pháp hệ thống đưa ra tuân thủ các quy định:

==> Vấn đề 1:

category dựa vào yêu cầu cấu trúc phân loại 1 sản phẩm ngoài cho phép sản phẩm được sắp xếp theo danh mục ra cần xác định được sản phẩm đó là loại:

-Hàng hóa.

-Thành Phẩm

-Nguyên Vật Liệu

-công cụ dụng cụ.

Phân tích vấn đề một sản phẩm có thể vừa là hàng hóa vừa là thành phẩm.

Vừa là hàng hóa vừa là nguyên vật liệu nếu vậy phần phân loại sản phẩm này ta cần phải tạo thêm một phần nữa gọi là xác định loại sản phẩm còn category thì là phân loại sản phẩm.

Thực tế nghiệp vụ:

* *Ví dụ 1*: Nhà hàng/Quán cà phê mua Cà phê hạt đóng gói. Khi bán nguyên gói cho khách thì đóng vai trò là **Hàng hóa (TK 156)**; khi đưa vào quầy bar để pha chế bán ly thì đóng vai trò là **Nguyên vật liệu (TK 152)**[1].

* *Ví dụ 2*: Siêu thị mua thịt heo miếng lớn về bán trực tiếp (**Hàng hóa**), hoặc đưa vào bếp nội bộ chế biến thành hộp thịt kho bán lẻ (**Thành phẩm - TK 155**)

```
**Quy định hạch toán kế toán**: Căn cứ quy định kế toán, trường hợp hàng hóa mua về vừa dùng để bán vừa dùng làm nguyên vật liệu mà tại thời điểm mua chưa phân biệt được rõ ràng mục đích thì doanh nghiệp phản ánh ban đầu vào **Tài khoản 152 - Nguyên liệu, vật liệu**[2]. Hàng mua về xác định dùng làm NVL hoặc CCDC cho sản xuất kinh doanh thì ghi nhận vào TK 152 hoặc TK 153 chứ không phản ánh vào TK 156.

**Giải pháp thiết kế hệ thống**:
* Tách riêng 2 trường dữ liệu: `Category_ID` (Danh mục kinh doanh) và `Product_Type` (Loại tài sản kế toán mặc định: *156, 155, 152, 153*).
* Cho phép tính năng **Chuyển đổi mục đích sử dụng / Xuất kho nội bộ**: Khi xuất hàng hóa (TK 156) sang quầy pha chế/chế biến, hệ thống sẽ sinh chứng từ chuyển kho/chuyển loại tài sản từ TK 156 sang TK 152 để hạch toán giá vốn chính xác.
```

### Trích P2 — Giá có thuế và doanh thu

==> 2\. Phân hệ Quản lý Giá tiền (Pricing Management)

======> Yêu cầu về thuế:

Bóc tách Thuế gián thu tự động: Doanh thu ghi nhận trên sổ kế toán phải phản ánh theo giá chưa có thuế gián thu9. Hệ thống cần hỗ trợ cấu hình giá bán niêm yết (đã gồm thuế) và tự động bóc tách theo công thức:

Doanh thu chưa thuế (TK 511) = Giá niêm yết(Đã gồm thuế)/ 1 + Thuế suất GTGT.

Thuế GTGT đầu ra (TK 3331) = Giá niêm yếu - Doanh thu chưa thuế.

Bản chất sự khác biệt giá niêm yếu với doanh thu chưa thuế:

- Góc nhìn bán hàng B2C hoặc bán lẻ: khách hàng mua hàng chỉ quan tâm đến giá thanh toán cuối cùng (giá niêm yết) như khách nhìn biển giá 108.000VND và trả đúng 108.000VNĐ khách không cần tính xem trong đó bao nhiêu là tiền thuế.
- Góc nhìn kế toán và thuế B2B hoặc sổ sách: theo luật thuế GTGT và thông tư 99/2025/TT-BTC, doanh thu của doanh nghiệp TK 511 bắt buộc phải là giá chưa thuế. Số tiền thuế GTGT thu hộ nhà nước phải ghi nhận riêng vào TK 3331 chứ không được tính vào doanh thu của cửa hàng.

Ví dụ số liệu cụ thể:

Giá niêm yết thu của khách: 108.000VND

THuế GTGT 8%:

Doanh thu chưa thuế TK 511 = 108.000/1+0,08 = 100.000VNĐ

Thuế GTGT đầu ra TK 3331 = 108.000 - 100.000 = 8.000VNĐ

### Trích P3 — Hạch toán khuyến mại và điểm thưởng

===> Logic hạch toán kế toán tự động (Thông tư 99/2025/TT-BTC).

Đây là phần quan trọng nhất để hệ thống tự động sinh chứng từ kế toán chính xác mà người dùng POs không cần can thiệp.

Trường hợp 1: khuyến mại không kèm điều kiện mua hàng (Xuất hàng tặng không thu tiền)

. Bản chất nghiệp vụ: Doanh nghiệp đưa hàng mẫu, tặng quà tri ân khách hàng mà khách không phải mua bất kỳ sản phẩm nào

. Xử lý kế toán: giá trị xuất kho của hàng tặng được tính vào chi phí bán hàng TK 641.

. Bút toán tự động của hệ thống:\

. Ghi Nhận Giá vốn hàng tặng: Nợ TK 641/ Có TK 156 hoặc 155 theo giá gốc xuất kho

. Lưu ý không ghi nhận doanh thu TK511

Trường hợp 2: Khuyến mại kèm điều kiện mua hàng Ví dụ Mua A tặng B mua 2 tặng 1.

. Bản chất nghiệp vụ: Khách hàng chỉ nhận được sản phẩm tặng kèm khi đã mua sản phẩm chính. Bản chất kế toán của giao dịch này là Giảm giá hàng bán.

. Xử lý kế toán: Tổng số tiền thực thu của khách phải được phân bổ doanh thu cho cả sản phẩm bán chính (A) và sản phẩm tặng kèm (B); đồng thời giá trị hàng tặng kèm B được hạch toán vào Giá vốn hàng bán (TK 632).

. Công thức phân bổ doanh thu tự động trên Đơn hàng: Giả sử khách mua sản phẩm A (giá niêm yết 100k) được tặng sản phẩm B (giá niêm yết 50k). Tổng tiền thu của khách là 100k.

Doanh thu phân bổ A = 100.000 x 100.000/100.000 + 50.000 = 66.667VNĐ

Doanh thu phân bổ B (hàng tặng) = 100.000x 50.000/100.000 + 50.000 = 33.333VNĐ

. Bút toán tự động của hệ thống:

1. Ghi nhận Doanh thu:

Nợ TK 111/112/131: 100.000 VNĐ (Tổng tiền thực thu).

Có TK 511 (Chi tiết A): 66.667 VNĐ.

Có TK 511 (Chi tiết B): 33.333 VNĐ

2.Ghi nhận Giá vốn:

Nợ TK 632 (Chi tiết A) / Có TK 156 (A)

Nợ TK 632 (Chi tiết B) / Có TK 156 (B) (Hàng tặng kèm ghi nhận vào Giá vốn chứ KHÔNG ghi vào 641)11more_horiz.

Trường hợp 3: Chương trình tích điểm/ khách hàn thân thiết.

Bản chất nghiệp vụ: Khi mua hàng, khách được tích điểm thưởng để quy đổi thành hàng hóa/dịch vụ miễn phí hoặc khoản giảm giá trong tương lai.

Xử lý kế toán: Tại thời điểm bán hàng, doanh nghiệp chưa được hạch toán 100% doanh thu. Phần doanh thu tương ứng với giá trị hợp lý của điểm thưởng phải hoãn lại và treo vào Doanh thu chờ phân bổ (TK 3387).

Luồng xử lý trên phần mềm:

Tại thời điểm mua hàng & tích điểm:

Giả sử Đơn hàng 1.000.000 VNĐ, tích được 50 điểm (quy đổi tương đương 50.000 VNĐ ưu đãi trong tương lai).

Doanh thu ghi nhận ngay (TK 511): 1.000.000 - 50.000 = 950.000VNĐ.

Treo doanh thu chờ phân bổ (TK 3387): 50.000VNĐ.

Bút toán: Nợ TK 111/112: 1.000.000 / Có TK 511: 950.000 / Có TK 3387: 50.000.

Khi khách hàng ĐỔI ĐIỂM lấy hàng/giảm giá ở đơn sau:

Hệ thống kết chuyển: Nợ TK 3387 / Có TK 511: 50.000 VNĐ (Chuyển doanh thu chờ phân bổ thành doanh thu thực hiện).

Khi điểm HẾT HẠN SỬ DỤNG mà khách không đổi:Hệ thống tự động kết chuyển phần điểm hết hạn: Nợ TK 3387 / Có TK 511: 50.000 VNĐ/

### Trích P4 — Phương pháp giá xuất kho

B. Thuật toán tính Giá xuất kho (Căn cứ Thông tư 99/2025/TT-BTC)

Hệ thống phải hỗ trợ 3 phương pháp tính giá xuất kho chuẩn quy định và bắt buộc phải **áp dụng nhất quán trong suốt kỳ kế toán**:

**Thực tế đích danh theo lô**:

* **Cách vận hành**: Khi xuất kho lô nào, hệ thống lấy đúng đơn giá nhập thực tế của chính lô đó[3].

* **Ứng dụng**: Phù hợp cho hàng hóa có giá trị cao, sản phẩm dễ nhận diện hoặc doanh nghiệp quản lý lô rất chặt chẽ.

**Nhập trước - Xuất trước (FIFO)**:

* **Cách vận hành**: Giả định lô hàng mua trước sẽ xuất trước[4]. Giá trị xuất kho tính theo đơn giá của lô mua đầu kỳ hoặc gần đầu kỳ; giá trị tồn kho cuối kỳ tính theo đơn giá của lô mua gần cuối kỳ[4].

* **Ứng dụng**: Phù hợp cho ngành hàng thực phẩm, tiêu dùng nhanh, mỹ phẩm.

**Bình quân gia quyền (Weighted Average)**:

* **Cách vận hành**: Giá trị từng mặt hàng tồn kho được tính theo giá trị trung bình của hàng tồn kho đầu kỳ và hàng nhập trong kỳ[3].

* **Thiết kế hệ thống**: Hỗ trợ 2 chế độ:

* *Bình quân sau mỗi lần nhập (Bình quân tức thời - Liên tục)*: Cập nhật lại đơn giá bình quân ngay sau khi phát sinh một Phiếu nhập kho mới.

* *Bình quân cuối kỳ*: Cuối tháng mới tính đơn giá bình quân để chạy phân bổ giá vốn đồng loạt cho tất cả các đơn hàng trong tháng.

### Trích E-Invoice — Thuế đầu vào, điều chỉnh và ghi sổ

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
- **Về phía Modular Accounting**: Căn cứ dữ liệu Hóa đơn đã phát hành/tiếp nhận để tự động lập **Sổ Nhật ký bán hàng (Mẫu S03a4-DN)**[9], **Bảng kê Thuế GTGT đầu ra/đầu vào**, và ghi sổ Nhật ký chung/Sổ Cái
- **Về phía Modular Accounting**: Ngay khi hóa đơn hợp lệ được phát hành, hệ thống tự động trích xuất số liệu ghi vào **Sổ Nhật ký bán hàng (Mẫu S03a4-DN)**, đẩy vào **Bảng kê Thuế GTGT đầu ra**, và hạch toán Nợ TK 111/112/131 - Có TK 511, Có TK 3331.

[TAX-01 — Quản trị danh mục thuế](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/TAX-01%20%E2%80%94%20Qu%E1%BA%A3n%20tr%E1%BB%8B%20danh%20m%E1%BB%A5c%20thu%E1%BA%BF%20433185022afc81be928ad27642b8e38d.md)

[TAX-02 — Phân giải thuế giao dịch](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/TAX-02%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20thu%E1%BA%BF%20giao%20d%E1%BB%8Bch%20433185022afc8167bf9dee27c616d092.md)

[ACC-01 — Setup kế toán và số dư đầu](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-01%20%E2%80%94%20Setup%20k%E1%BA%BF%20to%C3%A1n%20v%C3%A0%20s%E1%BB%91%20d%C6%B0%20%C4%91%E1%BA%A7u%20433185022afc8105ac7acf23149269cb.md)

[ACC-02 — Ghi nhận nghiệp vụ](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-02%20%E2%80%94%20Ghi%20nh%E1%BA%ADn%20nghi%E1%BB%87p%20v%E1%BB%A5%20433185022afc8138b29afc9044fbc38f.md)

[ACC-03 — Giá vốn và tài sản](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-03%20%E2%80%94%20Gi%C3%A1%20v%E1%BB%91n%20v%C3%A0%20t%C3%A0i%20s%E1%BA%A3n%20433185022afc8172a231fb3eacdee93e.md)

[ACC-04 — Khuyến mại/điểm thưởng](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-04%20%E2%80%94%20Khuy%E1%BA%BFn%20m%E1%BA%A1i%20%C4%91i%E1%BB%83m%20th%C6%B0%E1%BB%9Fng%20433185022afc81478e61d7c8854e4960.md)

[ACC-05 — Công nợ/tiền và đối soát](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-05%20%E2%80%94%20C%C3%B4ng%20n%E1%BB%A3%20ti%E1%BB%81n%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81748165c24945df757f.md)

[ACC-06 — Khóa kỳ](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-06%20%E2%80%94%20Kh%C3%B3a%20k%E1%BB%B3%20433185022afc81ed9a9cf8e95fdcd197.md)

[ACC-07 — Điều chỉnh sai sót](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-07%20%E2%80%94%20%C4%90i%E1%BB%81u%20ch%E1%BB%89nh%20sai%20s%C3%B3t%20433185022afc817c973fdf243a5091e3.md)

[ACC-08 — Sổ và báo cáo thuế](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-08%20%E2%80%94%20S%E1%BB%95%20v%C3%A0%20b%C3%A1o%20c%C3%A1o%20thu%E1%BA%BF%20433185022afc81acb392f0acd6648127.md)

[ACC-09 — Ngừng chức năng](08%20%C2%B7%20Modular%20Accounting%20&%20Tax/ACC-09%20%E2%80%94%20Ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81d39d5ed344329937cd.md)