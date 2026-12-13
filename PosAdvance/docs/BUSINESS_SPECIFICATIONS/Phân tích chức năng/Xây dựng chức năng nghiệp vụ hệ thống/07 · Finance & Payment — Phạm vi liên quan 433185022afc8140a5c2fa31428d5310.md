# 07 · Finance & Payment — Phạm vi liên quan

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Finance quản lý tiền thực thu/chi, thanh toán, hoàn tiền, ca tiền mặt, đối soát và công nợ khi áp dụng. Có thể chạy độc lập như sổ thu chi; không tạo Order hoặc kế toán giả.

## 2. Business Rules

- FIN-BR-01: Group Capability duy nhất, scope quỹ/tài khoản/Store/Merchant đúng chủ thể và actor. Không mặc nhiên Group là chủ thể pháp lý. Setup tài khoản, phương thức và dữ liệu đầu kỳ khi cần, không coi số tài khoản là kết nối.
- FIN-BR-02: Receipt/Expense ghi dòng tiền thực tế, thời điểm, nguồn, loại giao dịch và chứng cứ. Chuyển nội bộ có hai vế liên kết và loại trừ khỏi tổng thu/chi hợp nhất phù hợp; không đồng nhất tiền vào với doanh thu, tiền ra với chi phí, net cash với lợi nhuận.
- FIN-BR-03: Payment gắn obligation nguồn đã xác minh hoặc khoản thu độc lập; số tiền/currency backend kiểm tra, allocation không vượt số còn phải thanh toán trừ trường hợp tiền thừa/ứng trước được định nghĩa. Tiền thối không phải doanh thu. Hỗ trợ partial/multi-method khi enabled, không tự coi khoản còn thiếu đã thu.
- FIN-BR-04: Cash: actor xác nhận tiền thực nhận và ghi chứng cứ; bank/provider: verified response/webhook hoặc đối soát có chứng cứ; client không quyết định SUCCESS. Intent PENDING, SUCCESS, FAILED, UNKNOWN theo source; UNKNOWN không tự thất bại, không retry charge mù. External idempotency và provider event dedup; recheck amount/currency/source/merchant/signature.
- FIN-BR-05: Refund tham chiếu payment/return hợp lệ, giới hạn tổng đã thu trừ hoàn trước; trạng thái hoàn tiền tách với return và invoice adjustment. External refund pending/unknown giữ nghĩa vụ, không đánh dấu thành công giả. Không xóa Payment, reversal/adjustment có chứng cứ và kỳ hợp lệ.
- FIN-BR-06: công nợ phải thu/phải trả theo obligation, counterparty, due date và allocation; không tạo debt từ mọi draft; payment partial giảm số dư đúng nguồn. Trả trước/ứng trước không tự ghi doanh thu. Accounting sở hữu journal, Finance không tự định khoản.
- FIN-BR-07: cash shift nếu dùng: opening cash có chứng cứ, thu/chi ca, kiểm đếm thực tế, chênh lệch có lý do/duyệt; close không sửa payment nguồn. Không bắt ca tiền mặt cho mọi mô hình.
- FIN-BR-08: bank import/webhook dedup theo provider ref và scope, không tự match mơ hồ; manual match có quyền/audit; không ghi hai dòng tiền cho cùng nguồn. Tắt chức năng phải xử lý pending, unknown, refund, reconciliation và obligations theo rule.
- FIN-BR-09: giao dịch nội bộ cùng DB nguyên tử khi cần; external provider không cùng transaction, durable request/evidence và retry safe; không gọi network khi giữ lock. Không lộ secret, token, tài khoản nhạy cảm.

## 3. Dữ liệu và contract logic

MoneyAccount/CashRegister, CashMovement/Receipt/Expense, PaymentIntent/Payment, PaymentAllocation, Refund, ReconciliationEvidence, Receivable/Payable obligation, CashShift; reuse source, không mặc định tạo bảng mới. Order cung cấp source obligation qua consumer-owned lookup port; Finance không đọc repository Order. Accounting nhận evidence thu/chi và công nợ theo recognition rules. Document phiếu thu/chi; bank adapter/provider riêng. API logic recordReceipt/Expense/Transfer, createPayment/confirm/reconcile/refund, allocate, shift open/close, query; idempotency, version, scope, amount decimal.

## 4. Danh sách Use Case

9 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| FIN-01 | [FIN-01 — Setup quỹ và tài khoản](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-01%20%E2%80%94%20Setup%20qu%E1%BB%B9%20v%C3%A0%20t%C3%A0i%20kho%E1%BA%A3n%20433185022afc8140af5ad3c628c26a61.md) |
| FIN-02 | [FIN-02 — Thu chi độc lập](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-02%20%E2%80%94%20Thu%20chi%20%C4%91%E1%BB%99c%20l%E1%BA%ADp%20433185022afc817e8bbed4cff7dd1c21.md) |
| FIN-03 | [FIN-03 — Chuyển nội bộ](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-03%20%E2%80%94%20Chuy%E1%BB%83n%20n%E1%BB%99i%20b%E1%BB%99%20433185022afc81528f64f5ddd6e2ddeb.md) |
| FIN-04 | [FIN-04 — Thanh toán đơn](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-04%20%E2%80%94%20Thanh%20to%C3%A1n%20%C4%91%C6%A1n%20433185022afc81a2ab52e3fb44c0686d.md) |
| FIN-05 | [FIN-05 — Provider và đối soát](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-05%20%E2%80%94%20Provider%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81dfa172c29b857ca80f.md) |
| FIN-06 | [FIN-06 — Hoàn tiền](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-06%20%E2%80%94%20Ho%C3%A0n%20ti%E1%BB%81n%20433185022afc8158a4a7cc10c1248139.md) |
| FIN-07 | [FIN-07 — Công nợ](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-07%20%E2%80%94%20C%C3%B4ng%20n%E1%BB%A3%20433185022afc8170b60be4e3b13dc358.md) |
| FIN-08 | [FIN-08 — Ca tiền mặt](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-08%20%E2%80%94%20Ca%20ti%E1%BB%81n%20m%E1%BA%B7t%20433185022afc81a7a08afbef062c57da.md) |
| FIN-09 | [FIN-09 — Báo cáo và ngừng chức năng](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-09%20%E2%80%94%20B%C3%A1o%20c%C3%A1o%20v%C3%A0%20ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81938b1bf92173ef2491.md) |

## 5. Nguồn và giới hạn

TL-00–03; Finance độc lập, bank integration tùy khả năng source. Thiết kế được ủy quyền. Đối chiếu Payment/Finance, CashShift, provider/reconciliation contract; chưa xác minh source/build/test. Không áp công thức kế toán thuế đồng nhất cho mọi chủ thể.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Đây chỉ là trích dẫn liên phân hệ, vì nguồn không có mục Finance độc lập. Không suy tiền đã thu đồng nhất doanh thu; định khoản và điều kiện khấu trừ được nghiên cứu tại [08 · Modular Accounting & Tax](08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md).

</aside>

### Trích các nội dung liên quan thu, chi, công nợ, đối soát

### P2 — Giá thu của khách và doanh thu chưa thuế

Bản chất sự khác biệt giá niêm yếu với doanh thu chưa thuế:

- Góc nhìn bán hàng B2C hoặc bán lẻ: khách hàng mua hàng chỉ quan tâm đến giá thanh toán cuối cùng (giá niêm yết) như khách nhìn biển giá 108.000VND và trả đúng 108.000VNĐ khách không cần tính xem trong đó bao nhiêu là tiền thuế.
- Góc nhìn kế toán và thuế B2B hoặc sổ sách: theo luật thuế GTGT và thông tư 99/2025/TT-BTC, doanh thu của doanh nghiệp TK 511 bắt buộc phải là giá chưa thuế. Số tiền thuế GTGT thu hộ nhà nước phải ghi nhận riêng vào TK 3331 chứ không được tính vào doanh thu của cửa hàng.

Ví dụ số liệu cụ thể:

Giá niêm yết thu của khách: 108.000VND

THuế GTGT 8%:

Doanh thu chưa thuế TK 511 = 108.000/1+0,08 = 100.000VNĐ

Thuế GTGT đầu ra TK 3331 = 108.000 - 100.000 = 8.000VNĐ

### Bút toán bán hàng và công nợ

- **Mapping Tài khoản tự động (Account Mapping Engine)**: Cho phép cấu hình luồng định khoản ngầm cho từng nghiệp vụ bán hàng, mua hàng, khuyến mại mà người dùng POS không cần biết nghiệp vụ kế toán:
    - *Bán hàng*: Tự động định khoản **Nợ TK 111/112/131** - **Có TK 511** (Doanh thu chưa thuế) - **Có TK 3331** (Thuế GTGT đầu ra).
    - *Giá vốn*: **Nợ TK 632** - **Có TK 156** (hoặc TK 155).
    - *Khuyến mại mua A tặng B*: Tự động phân bổ doanh thu vào **TK 511** cho cả 2 sản phẩm và đẩy giá trị quà tặng vào **TK 632**.
    - *Tích điểm thưởng*: Tự động treo phần doanh thu ưu đãi tương lai vào **TK 3387** (Doanh thu chưa thực hiện).

### Hóa đơn đầu vào và công nợ nhà cung cấp

- **Tự động đối soát với Phiếu Nhập Kho (Mẫu 01-VT)**:
    - Đọc dữ liệu chi tiết từng dòng SKU trên hóa đơn đầu vào, tự động gợi ý ghép nối (mapping) với **Phiếu nhập kho** tương ứng[4].
    - Sinh bút toán kế toán ghi nhận nợ phải trả nhà cung cấp: **Nợ TK 152/156/242/642** \- **Nợ TK 1331** (Thuế GTGT khấu trừ) - **Có TK 331**

### Chứng từ thu, chi

#### a. Quản lý Mẫu phiếu & Cấu hình Chứng từ (Template Engine)

- **Kho Mẫu phiếu chuẩn**: Lưu trữ sẵn các mẫu chứng từ kế toán theo quy định tại Phụ lục I Thông tư 99/2025/TT-BTC:
    - *Mẫu 01-VT*: Phiếu nhập kho.
    - *Mẫu 02-VT*: Phiếu xuất kho.
    - *Mẫu 01-TT*: Phiếu thu.
    - *Mẫu 02-TT*: Phiếu chi.
    - *Mẫu 05-VT*: Biên bản kiểm kê kho.
- **Cho phép tùy biến mẫu (Customization)**: Cho phép doanh nghiệp thêm logo, địa chỉ, bổ sung các trường thông tin quản trị nội bộ nhưng vẫn giữ nguyên các nội dung bắt buộc theo Điều 16 Luật Kế toán.

### Tích điểm — khoản thu và doanh thu chờ phân bổ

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

[FIN-01 — Setup quỹ và tài khoản](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-01%20%E2%80%94%20Setup%20qu%E1%BB%B9%20v%C3%A0%20t%C3%A0i%20kho%E1%BA%A3n%20433185022afc8140af5ad3c628c26a61.md)

[FIN-02 — Thu chi độc lập](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-02%20%E2%80%94%20Thu%20chi%20%C4%91%E1%BB%99c%20l%E1%BA%ADp%20433185022afc817e8bbed4cff7dd1c21.md)

[FIN-03 — Chuyển nội bộ](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-03%20%E2%80%94%20Chuy%E1%BB%83n%20n%E1%BB%99i%20b%E1%BB%99%20433185022afc81528f64f5ddd6e2ddeb.md)

[FIN-04 — Thanh toán đơn](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-04%20%E2%80%94%20Thanh%20to%C3%A1n%20%C4%91%C6%A1n%20433185022afc81a2ab52e3fb44c0686d.md)

[FIN-05 — Provider và đối soát](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-05%20%E2%80%94%20Provider%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81dfa172c29b857ca80f.md)

[FIN-06 — Hoàn tiền](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-06%20%E2%80%94%20Ho%C3%A0n%20ti%E1%BB%81n%20433185022afc8158a4a7cc10c1248139.md)

[FIN-07 — Công nợ](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-07%20%E2%80%94%20C%C3%B4ng%20n%E1%BB%A3%20433185022afc8170b60be4e3b13dc358.md)

[FIN-08 — Ca tiền mặt](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-08%20%E2%80%94%20Ca%20ti%E1%BB%81n%20m%E1%BA%B7t%20433185022afc81a7a08afbef062c57da.md)

[FIN-09 — Báo cáo và ngừng chức năng](07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan/FIN-09%20%E2%80%94%20B%C3%A1o%20c%C3%A1o%20v%C3%A0%20ng%E1%BB%ABng%20ch%E1%BB%A9c%20n%C4%83ng%20433185022afc81938b1bf92173ef2491.md)