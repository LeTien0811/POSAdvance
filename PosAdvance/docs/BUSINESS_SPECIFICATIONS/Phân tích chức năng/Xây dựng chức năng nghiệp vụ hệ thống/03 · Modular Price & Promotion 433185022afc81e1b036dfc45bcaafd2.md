# 03 · Modular Price & Promotion

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Một giá bán được xác nhận và có hiệu lực cho mỗi ngữ cảnh bán; ưu đãi được tính nhất quán, truy vết và không lộ giá vốn. Simple: một giá mặc định. Advanced: bảng giá, lịch hiệu lực, gợi ý giá và promotion theo nhu cầu.

## 2. Business Rules

- PRI-BR-01: giá nhập lúc tạo Product là trước VAT, >0; giá khách trả được backend tính theo thuế áp dụng. Không tự cộng margin lần nữa. Giá 0 do Promotion hợp lệ, không phải giá mặc định.
- PRI-BR-02: Price sở hữu giá, Product không tự tính giá từ lot. Giá mặc định Merchant; bảng giá theo Store/nhóm khách/quy cách chỉ khi Group bật chức năng tương ứng, không phải override Capability. Chọn đúng một giá theo thứ tự rõ ràng: bảng giá được gán hợp lệ cho ngữ cảnh > giá mặc định quy cách. Không cho hai giá cùng ưu tiên/hiệu lực mơ hồ; thiếu giá chặn bán.
- PRI-BR-03: giá có thời gian hiệu lực và lịch sử bất biến sau sử dụng; cập nhật tạo revision mới, không sửa Order đã xác nhận. Giá theo quy cách có thể khác hệ số đơn vị; không lấy giá vốn lot ngẫu nhiên làm giá POS.
- PRI-BR-04: giá nhập/giá vốn chỉ gợi ý cho người có quyền. Markup trên cost = cost × (1 + tỷ lệ); gross margin trên giá bán là khái niệm khác. Không tự áp giá gợi ý, phải xác nhận và lập hiệu lực. Chỉ hiển thị giá niêm yết, ưu đãi, thuế và tổng khách trả tại POS/biên lai.
- PRO-BR-01: giảm giá trực tiếp, mua A tặng B, điểm thưởng là các loại nghiệp vụ khác nhau. V1 giảm giá và quà tặng; loyalty mở rộng khi setup đủ ledger/đối soát và quy tắc hạch toán. Không engine DSL tổng quát.
- PRO-BR-02: Draft → xác minh điều kiện/pháp lý → hiệu lực → kết thúc/tạm dừng; tên trạng thái logic. Kiểm tra ngày, phạm vi, sản phẩm, số lượng, budget/limit nếu dùng, quyền và khả năng áp dụng. Điều kiện thông báo/đăng ký và trần giảm phải được xác minh theo hình thức, ngoại lệ, văn bản hiệu lực; không hardcode 50% cho mọi tình huống, không checkbox bypass.
- PRO-BR-03: mặc định không stack chương trình trên cùng dòng; nếu cấu hình stacking hợp lệ, thứ tự rõ ràng, không giảm dưới 0; backend chọn theo ưu tiên xác nhận, tie không tự quyết. Giữ snapshot điều kiện, discount phân bổ, quà tặng, điểm và source. Giữ tổng phân bổ bằng tổng ưu đãi, xử lý rounding residual xác định.
- PRO-BR-04: khuyến mại có/không điều kiện và loyalty có bằng chứng riêng cho Accounting/Tax; không đồng nhất giá hóa đơn, doanh thu phân bổ và giá vốn. Hàng tặng tracked vẫn xuất kho; không giả thanh toán.
- PRO-BR-05: hạn chế quyền xem cost, margin và quản trị chương trình; kiểm tra scope trước query/mutation; không sửa lịch sử chương trình đã dùng.

## 3. Dữ liệu và contract logic

Pricebook, PriceEntry (product/unit/scope/effectiveFrom/To/netPrice/currency/version), promotion definition/revision, eligibility, benefit, usage/claim; loyalty balance/ledger chỉ nếu áp dụng. Tên không xác lập bảng mới. Pricing cung cấp quote cho Order; Stock cung cấp cost evidence qua port, không phụ thuộc ngược Order; Tax xử lý thuế; Accounting xử lý phân bổ ghi sổ. Input product/unit/qty/context/time, output priceRevision, netPrice, discount, benefit/evidence; backend không tin giá client.

## 4. Danh sách Use Case

8 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| PRI-01 | [PRI-01 — Tạo giá mặc định](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-01%20%E2%80%94%20T%E1%BA%A1o%20gi%C3%A1%20m%E1%BA%B7c%20%C4%91%E1%BB%8Bnh%20433185022afc81808525d0b248f6e20b.md) |
| PRI-02 | [PRI-02 — Quản lý bảng giá và lịch](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-02%20%E2%80%94%20Qu%E1%BA%A3n%20l%C3%BD%20b%E1%BA%A3ng%20gi%C3%A1%20v%C3%A0%20l%E1%BB%8Bch%20433185022afc815a85a2e9a75f77e7ef.md) |
| PRI-03 | [PRI-03 — Gợi ý từ giá nhập](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-03%20%E2%80%94%20G%E1%BB%A3i%20%C3%BD%20t%E1%BB%AB%20gi%C3%A1%20nh%E1%BA%ADp%20433185022afc8113ba45dcfdacf42b8d.md) |
| PRI-04 | [PRI-04 — Phân giải giá bán](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-04%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20gi%C3%A1%20b%C3%A1n%20433185022afc817e8227ee4c7c78071a.md) |
| PRO-01 | [PRO-01 — Tạo và xác nhận chương trình](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-01%20%E2%80%94%20T%E1%BA%A1o%20v%C3%A0%20x%C3%A1c%20nh%E1%BA%ADn%20ch%C6%B0%C6%A1ng%20tr%C3%ACnh%20433185022afc8111a157e37437d3bb12.md) |
| PRO-02 | [PRO-02 — Tính ưu đãi và giữ bằng chứng](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-02%20%E2%80%94%20T%C3%ADnh%20%C6%B0u%20%C4%91%C3%A3i%20v%C3%A0%20gi%E1%BB%AF%20b%E1%BA%B1ng%20ch%E1%BB%A9ng%20433185022afc8161b3fcfe5e3a90966b.md) |
| PRO-03 | [PRO-03 — Dừng chương trình](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-03%20%E2%80%94%20D%E1%BB%ABng%20ch%C6%B0%C6%A1ng%20tr%C3%ACnh%20433185022afc814fa778ef8933ab1ea7.md) |
| PRO-04 | [PRO-04 — Loyalty nâng cao](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-04%20%E2%80%94%20Loyalty%20n%C3%A2ng%20cao%20433185022afc81b6a854ef2d252d004a.md) |

## 5. Nguồn, tích hợp và giới hạn

Owner CP-R02 thay đề xuất nhập giá gồm VAT trong tư liệu cũ. Thiết kế ưu tiên, stacking và loyalty là quyết định được ủy quyền, chờ review tổng thể. Nghiên cứu NĐ 81/2018, 239/2026 và TT99 chưa kiểm chứng điều khoản/hiệu lực; không bật promotion cần tuân thủ khi rule pháp lý chưa xác minh. Antigravity đối chiếu pricebook, promotion, scheduled pricing, UI và caller; chưa xác minh source/build/test.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Giữ nguyên cách viết và các ví dụ nguồn; công thức có mẫu số cần diễn giải lại bằng ngoặc khi thiết kế. Các mức VAT, hạn mức khuyến mại, ngoại lệ, nghị định, cách hạch toán và tỷ lệ margin trong tư liệu chưa đối chiếu chính thống.

</aside>

### P2 — Pricing Management và P3 — Promotion Management (toàn văn)

==> 2\. Phân hệ Quản lý Giá tiền (Pricing Management)

======> Yêu cầu về thuế:

Bóc tách Thuế gián thu tự động: Doanh thu ghi nhận trên sổ kế toán phải phản ánh theo giá chưa có thuế gián thu9. Hệ thống cần hỗ trợ cấu hình giá bán niêm yết (đã gồm thuế) và tự động bóc tách theo công thức:

Doanh thu chưa thuế (TK 511) = Giá niêm yết(Đã gồm thuế)/ 1 + Thuế suất GTGT.

Thuế GTGT đầu ra (TK 3331) = Giá niêm yếu - Doanh thu chưa thuế.

Quản lý đa bảng giá (Pricebook): Hỗ trợ giá bán buôn, giá bán lẻ, giá theo cửa hàng hoặc nhóm khách hàng, nhưng luôn đảm bảo tính nhất quán khi đẩy dữ liệu sang hóa đơn GTGT.

Vấn đề hệ thống:

Hiện tại hệ thống đang còn tính giá đơn giản. Phục vụ người dùng chỉ sử dụng hệ thống để ghi nhận đơn hàng quản lý sản phẩm bằng cách tạo sản phẩm gán giá nhập tay và không quan sát tồn kho sản phẩm. Nó làm tăng độ phức tạp cho hệ thống giờ sẽ rút gọn lại.

*Phân tích:

Bản chất sự khác biệt giá niêm yếu với doanh thu chưa thuế:

- Góc nhìn bán hàng B2C hoặc bán lẻ: khách hàng mua hàng chỉ quan tâm đến giá thanh toán cuối cùng (giá niêm yết) như khách nhìn biển giá 108.000VND và trả đúng 108.000VNĐ khách không cần tính xem trong đó bao nhiêu là tiền thuế.
- Góc nhìn kế toán và thuế B2B hoặc sổ sách: theo luật thuế GTGT và thông tư 99/2025/TT-BTC, doanh thu của doanh nghiệp TK 511 bắt buộc phải là giá chưa thuế. Số tiền thuế GTGT thu hộ nhà nước phải ghi nhận riêng vào TK 3331 chứ không được tính vào doanh thu của cửa hàng.

Ví dụ số liệu cụ thể:

Giá niêm yết thu của khách: 108.000VND

THuế GTGT 8%:

Doanh thu chưa thuế TK 511 = 108.000/1+0,08 = 100.000VNĐ

Thuế GTGT đầu ra TK 3331 = 108.000 - 100.000 = 8.000VNĐ

*Logic xử lý chi tiết theo từng loại Thuế suất GTGT

Khi người dùng chọn các mức thuế khác nhau trên Form tạo sản phẩm, hệ thống sẽ áp dụng công thức ngầm như sau:

- Loại thuế GTGT 10% - 8% - 5% sẽ dùng công thức Giá Niêm Yết/ 1,1 - 1,08 - 1,05 thuộc công thức tính thuế GTGT đầu ra TK 3331 gá niêm yết - TK 511 bản chất kết toán của nó 10% là múc thuế suất chuẩn, 8% là mức thuế ưu đãi giảm, 5% là hàng thiết yếu nông sản.
- Còn loại 0%, không chịu thuế và kê khai không nộp thuế thuộc giá niêm yếu Không áp dụng công thức và bản chất kế toán của nó 0% là hàng xuất khẩu ..., KCT là sản phẩm nông nghiệp chưa chế biến... và KKKNT là đối tượng không phải kê khai, nộp thuế GTGT.

*Tóm lại luồng vận hành tối giản cho SME:

1. **Khởi tạo sản phẩm**: Người dùng nhập đúng **Giá bán thu tiền (Giá niêm yết)** và chọn **Thuế suất GTGT** của SKU.
2. **Lên Đơn hàng (Order/POS)**: UI hiển thị đúng Giá niêm yết để nhân viên bán hàng thu tiền khách.
3. **Tổng hợp dữ liệu / Xuất hóa đơn**: Hệ thống tự động bóc tách số tiền trên đơn hàng thành **Doanh thu chưa thuế (TK 511)** và **Thuế GTGT (TK 3331)** theo công thức chuẩn pháp lý

Điểm nghẽn thực tế & rủi ro khi triển khai

1. Nguồn thông tin giá bị lộ: Nếu màn hình pOs và hóa đơn giao cho khách hiển thị rõ  giá bán = giá nhập kho + mức công thêm (margin), đồng nghĩa với việc mình đang công khai giá vốn nhập hàng và tỷ lệ lợi nhuận gộp của cửa hàng cho người mua. khách hàng sẽ biết chính xác cửa hàng nhập món đồ đó bao nhiêu và đang lời của họ bao nhiêu, điều nay gây tâm lý bất lợi trong kinh doanh bán lẻ
2. Bài toán niêm yết và in tem nhãn: Theo luật bảo vệ quyền lợi người tiêu dùng và quy định quản lý thị trường, hàng hóa trưng bày tại cửa hàng bắt buộc phải niêm yết giá công khai (dán tem giá trên sản phẩm hoặc bảng giá trên kệ) để khách chọn trước khi mang ra quầy thanh toán.

Nếu tại thời điểm tạo sản phẩm và đưa hàng lên kệ chưa có giá bán niệm yếu chốt trước cửa hàng sẽ không thể in tem giá lên sản phẩm

Khách hàng không thể biết trước sản phẩm này có giá bao nhiêu cho đến khi nhân viên quét mã tại POS.

1. Xung đột giá bán giữa các lô hàng tồn kho:

Theo quy định kế toán hàng tồn kho đưcọ theo dõi chi tiết theo từng lô nhập.

- Giả sử lô A nhập tháng trước giá 100.00VND Công margin 20k ban 120k
- Lô B mới nhập tuần này giá 110k cộng margin 20k ban 130k

-> Kết quả tại pos khách hàng 2 mua sản phẩm từ lô A trả 120k, khách hàng B lấy đúng sản phẩm đó trên cùng 1 kệ nhưng rơi vào lô B phải trả 130k việc 2 khách mua cùng một mặt hàng tại cùng một cửa hàng với 2 giá khác nhau sẽ gây ra ranh cãi nghiệm trọng tại quầy pos.

1. Rủi ro khi bán àng âm kho hoặc chưa kịp nhập chứng từ: Trong thực tế bán lẻ của SME rất hay xảy ra trường hợp hàng đã về đến cửa hàng và bán ngay cho khách, nhưng nhân viên kho chưa kịp làm phiếu nhập kho (Mẫu 03-VT) vào hệ thống. Vấn đề này là do tôi gợi ý chỉ tính giá gốc từ phiếu nhập kho
2. Góc nhìn hóa đơn điện tử & kế toán: Về mặt pháp lý và hóa đơn GTGT cơ quan thuế quy định hóa đơn phải thể hiện đơn giá bán chưa tính thuế, tiền thuế GTGT và tổng tiền thanh toán. Thuế và kế toán không quan tâm giá bán đó được tính từ giá nhập cộng bao nhiêu margin, họ chỉ căn cứ và giá bán niêm yết đã thỏa thuận với khách hàng,

++++ Giải pháp cải tiến

Để đảm bảo biên lợi nhuận tự động theo giá nhập vừa khắc phục toàn bộ các điểm nghẽn thực tế ở trên, ta sẽ thiết kế luồng dữ liệu theo cấu trúc:

[Khai báo Product]

└── Khai báo SKU + VAT\_rate + Mức Margin mong muốn (% hoặc tiền cố định) + Mức giá định sẵn cho sản phẩm người dùng mong muốn

│

[Lập Phiếu Nhập Kho] ──► Hệ thống tự động gợi ý:

Giá bán đề xuất = Giá nhập + Margin (Người dùng xác nhận / điều chỉnh nhẹ)

│

[Lưu vào Bảng Giá (Pricebook)] ──► In Tem nhãn dán lên sản phẩm

│

[Lên Đơn POS / Xuất Hóa Đơn] ──► Quét mã bán theo Bảng giá đã chốt (Ẩn giá nhập, chỉ hiển thị: Giá niêm yết, Khuyến mại, VAT và Tổng thanh toán).

Các bước vận hành chi tiết:

1. Khi tạo product: Người dùng khai báo SKU, VAT_rate, PRoduct_tupe và đặc margin_rate (tỷ lệ lợi nhuận mong muốn, ví dụ 20%), Có thể giá bán cố định (yêu cầu nhập giá bán chưa tính thêm lợi nhuận vì hệ thống tự cộng).
2. Khi nhập kho: ngay khi kế toán hoặc thủ kho nhập đơn giá mua của lô hàng ví dụ 100k hệ thống tự động chạy công thức:

Giá bán gợi ý = giá nhập x (1+Margin_rate).

Hệ thống hiể thị ô gợi ý này cho phép người dùng xác nhận hoặc làm tròn số (ví dụ: tính ra 121.500VNĐ thì làm tròn thành 122.000VNĐ).

1. Cập nhật bảng giá: Mức giá sau khi chốt ở bước nhập kho sẽ được cập nhật làm giá bán niêm yết chính thức của SKU đó.
2. Hiển thị tại POS & hóa đơn:

Màn hình POS: quét mã ra ngay giá niêm yết (KHông cần tính toán phức tạp realtime), áp dụng promotion nếu có, bóc tách VAT_rate để hiển thị cho khác.

Bảo mật: giá nhập kho và tiền margin được giữ kín trong hệ thống kế toán quản trị, không hiển thị trên biên lai hoặc hóa đơn khách hàng

==> 3\. Phân hệ Quản lý Khuyến mại & Giảm giá (Promotion Management)

=====> Yêu cầu về thuế

Tương tự quy tắc vận hành chương trình khuyến mại, phân hệ này cần đáp ứng cả điều kiện pháp lý thương mại và nguyên tắc hạch toán:

- **Tuân thủ quy định pháp lý (Nghị định 81/2018/NĐ-CP & Nghị định 239/2026/NĐ-CP)**:
    - **Hạn mức giảm giá**: Cấu hình cảnh báo không cho phép tạo chương trình giảm giá vượt quá **50%** giá bán ngay trước thời gian khuyến mại (trừ các chương trình khuyến mại tập trung hoặc hàng thực phẩm tươi sống)[10].
    - **Trạng thái pháp lý**: Thêm trường quản lý thông tin *"Số thông báo/xác nhận từ Sở Công Thương"* đối với các chương trình phải thông báo/đăng ký[10][11].
- **Xử lý logic hạch toán Kế toán (Thông tư 99/2025/TT-BTC)**:
    - **Khuyến mại không kèm điều kiện mua hàng**: Giá trị hàng xuất tặng được hệ thống tự động ghi nhận vào **Chi phí bán hàng (TK 641)**[12].
    - **Khuyến mại kèm điều kiện mua hàng (Ví dụ: Mua 2 tặng 1)**: Hệ thống phải tự động phân bổ tổng số tiền thu được để tính doanh thu cho cả sản phẩm bán và sản phẩm tặng kèm; đồng thời tính giá trị hàng tặng vào **Giá vốn hàng bán (TK 632)**[13][14].
    - **Chương trình tích điểm / Khách hàng thân thiết**: Phần doanh thu tương ứng với giá trị điểm thưởng quy đổi trong tương lai phải được hệ thống treo vào **Doanh thu chờ phân bổ (TK 3387)** thay vì ghi nhận 100% doanh thu ngay

--> Phần này cần thảo luận phân tích triển khai.

==> Phân tích & triển khai góc nhìn pháp lý.

Theo nghị định 81/2018/NĐ-CP và nghị định 239/2026/NĐ-CP việc chạy chương trình khuyến mại bị ràng buộc chặt chẽ bởi hạn mức và nghĩa vụ thông báo/đăng ký với cơ quan quản lý nhà nước.

1. Engine kiểm soát hạn mức giảm giá.

Quy tắc chuẩn: Giá trị giảm tối đa không được vượt quá 50% giá bán ngay trước thời gian khuyến mại.

Thiết kế hệ thống:

Khi người dùng tạo chương trình khuyến mại loại Direct Discount (%), nếu nhập tỷ lệ gảm >50%, hệ thống hiển thị cảnh báo.

Cấu hình ngoại lệ: Cung cấp nút tích chọn các trường hợp được phép giảm vượt 50% lên đến 100% theo quy định:

- Chương trình khuyến mại tập trung (Do cơ quan nhà nước tổ chức hoặc dịp lễ tết).
- Hàng thực phẩm tươi sống.
- Hàng hóa thuộc diện giải thể, phá sản, thay đổi địa điểm kinh doanh.
1. Quản lý trnajg thái và hồ sơ pháp lý.

Mỗi chương trình khuyến mại tạo ra trên hệ thống cần được quản lý theo luồng trạng thái: Dự thảo -> Đã thông báo/ đăng ký -> đã xác nhận -> Đang chạy -> tạm dừng/ kết

Trường dữ liệu bắt buộc lưu trữ:

Số công văn thông báo/ đăng ký gửi sở công thương.

Ngày thông báo/ ngày nhận xác nhận

Hình thức khuyến mại (Giảm giá, tặng hàng không thu tiền, may rủi, tích điểm...).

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

====>Tổng kết Mô hình Thiết kế UI/UX & Data Structure

Để người dùng SME dễ sử dụng, giao diện tạo Promotion chỉ cần thiết kế dạng **Wizard 3 bước**:
3. **Bước 1: Chọn Loại chương trình**: *Giảm giá đơn thuần*, *Mua A tặng B*, hoặc *Tích điểm thưởng*.
4. **Bước 2: Cài đặt Điều kiện & Ưu đãi**: Thiết kế các trường dữ liệu rõ ràng (`Hạn mức giảm %`, `SKU bán`, `SKU tặng`, `Tỷ lệ tích điểm`).
5. **Bước 3: Nhập thông tin Khai báo Pháp lý**: Nhập `Số thông báo/đăng ký Sở Công Thương` và chọn ngày hiệu lực

Màn hình POS khi thanh toán sẽ dựa trên Loại chương trình được áp dụng để tự động tính toán số tiền thu của khách và đẩy dữ liệu chính xác về các Tài khoản Kế toán tương ứng (TK 511, 632, 641, 3387) mà nhân viên bán hàng không cần thao tác gì thêm.

[PRI-01 — Tạo giá mặc định](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-01%20%E2%80%94%20T%E1%BA%A1o%20gi%C3%A1%20m%E1%BA%B7c%20%C4%91%E1%BB%8Bnh%20433185022afc81808525d0b248f6e20b.md)

[PRI-02 — Quản lý bảng giá và lịch](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-02%20%E2%80%94%20Qu%E1%BA%A3n%20l%C3%BD%20b%E1%BA%A3ng%20gi%C3%A1%20v%C3%A0%20l%E1%BB%8Bch%20433185022afc815a85a2e9a75f77e7ef.md)

[PRI-03 — Gợi ý từ giá nhập](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-03%20%E2%80%94%20G%E1%BB%A3i%20%C3%BD%20t%E1%BB%AB%20gi%C3%A1%20nh%E1%BA%ADp%20433185022afc8113ba45dcfdacf42b8d.md)

[PRI-04 — Phân giải giá bán](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRI-04%20%E2%80%94%20Ph%C3%A2n%20gi%E1%BA%A3i%20gi%C3%A1%20b%C3%A1n%20433185022afc817e8227ee4c7c78071a.md)

[PRO-01 — Tạo và xác nhận chương trình](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-01%20%E2%80%94%20T%E1%BA%A1o%20v%C3%A0%20x%C3%A1c%20nh%E1%BA%ADn%20ch%C6%B0%C6%A1ng%20tr%C3%ACnh%20433185022afc8111a157e37437d3bb12.md)

[PRO-02 — Tính ưu đãi và giữ bằng chứng](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-02%20%E2%80%94%20T%C3%ADnh%20%C6%B0u%20%C4%91%C3%A3i%20v%C3%A0%20gi%E1%BB%AF%20b%E1%BA%B1ng%20ch%E1%BB%A9ng%20433185022afc8161b3fcfe5e3a90966b.md)

[PRO-03 — Dừng chương trình](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-03%20%E2%80%94%20D%E1%BB%ABng%20ch%C6%B0%C6%A1ng%20tr%C3%ACnh%20433185022afc814fa778ef8933ab1ea7.md)

[PRO-04 — Loyalty nâng cao](03%20%C2%B7%20Modular%20Price%20&%20Promotion/PRO-04%20%E2%80%94%20Loyalty%20n%C3%A2ng%20cao%20433185022afc81b6a854ef2d252d004a.md)