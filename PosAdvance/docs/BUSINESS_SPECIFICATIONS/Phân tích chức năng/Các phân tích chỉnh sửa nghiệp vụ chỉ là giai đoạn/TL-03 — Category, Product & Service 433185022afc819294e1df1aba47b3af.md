# TL-03 — Category, Product & Service

<aside>
💬

**CLOSED — Owner giao ChatGPT chủ động hoàn thiện thiết kế; không yêu cầu thêm vòng hỏi đáp.** Phạm vi: danh mục kinh doanh, định nghĩa hàng hóa/dịch vụ, mã định danh, đơn vị tính và dữ liệu nền. Chưa chốt giá bán, valuation, quy trình sửa chữa dài, hạch toán hoặc luật thuế.

</aside>

## 1. Tài liệu gốc và quyết định đã có

- [01 · Modular Category](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md): DEC-CAT-01–05 đã duyệt; Category phẳng; đúng một Category hợp lệ cho mỗi Product ngay khi tạo, không multi-category; Category sở hữu assignment; Product sở hữu Product; ownership bất biến, code bất biến trong update thông thường; chặn ngưng Category còn Product ACTIVE phụ thuộc; Store chỉ đọc/sử dụng. SYSTEM Category hiện được tài liệu xác định là danh mục dùng chung do System quản trị, không phải tập danh mục của Group. Không hỏi lại các quyết định này.
- [02 · Modular Product](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md): đã có định hướng, chưa có đặc tả UC đầy đủ. Phần tư liệu thuế là nghiên cứu chưa kiểm chứng, không phải quy tắc pháp lý đã duyệt.
- TL-00–02: Group duy nhất sở hữu Capability; Merchant quản lý catalog; Store sử dụng theo quyền và readiness; hàng hóa/dịch vụ có thể chung Merchant và Order. Finance độc lập không bắt tạo Product. Không tự trừ tồn dịch vụ; không suy VAT hay loại tài sản từ Category.

## 2. Cơ sở phân tích

Category trả lời “xếp vào nhóm nào để tìm kiếm và báo cáo”; Product trả lời “đối tượng kinh doanh nào”; hàng hóa/dịch vụ mô tả bản chất đối tượng; chính sách tồn trả lời “có theo dõi lượng/lô hay không”; phân loại tài sản kế toán trả lời “đối tượng được sử dụng và ghi nhận thế nào”. Những trục này không đồng nhất. Ví dụ nhớt có thể bán chai hoặc sử dụng khi sửa xe; công thay nhớt không phải lượng tồn. Cùng một mã hàng có thể đổi mục đích sử dụng thông qua nghiệp vụ có chứng cứ, không sửa ngược lịch sử.

## 3. Câu hỏi thảo luận

### CP-Q01 — Product và Service: chung hay riêng?

Ví dụ chú Hùng bán nhớt, gương và công sửa xe. Cô tạp hóa chỉ bán hàng hóa. Nếu Service là một loại Product thì dùng chung catalog, Category, giá, giỏ và Order; vẫn có quy tắc riêng đối với tồn, đơn vị, thời gian thực hiện. Nếu tách Service thành domain riêng ngay, Order phải xử lý hai nguồn catalog và hai loại tham chiếu.

A: Một catalog Product có loại hàng hóa/dịch vụ, bổ sung dữ liệu chuyên biệt khi cần. B: Tách Service catalog độc lập ngay. Đề xuất A cho V1, không ép dịch vụ có SKU kho, lô hoặc tồn; quy trình sửa chữa dài phân tích tại TL-06. Cả hai loại đều tuân Single-Category nếu dùng chung Product.

**Owner trả lời CP-Q01:** Tôi nghĩ product là gộp chung cho dịch vụ và hàng hóa luôn cho gọn nó sẽ có 1 trường để check là service hay hàng hóa và bổ sung thêm nếu nó là service thì không cần SKU barcode hay check tồn kho

**ChatGPT review CP-Q01:** Đồng ý: một Product chung có trường phân biệt hàng hóa/dịch vụ, dịch vụ không cần SKU/Barcode và không kiểm tra/trừ tồn của chính dịch vụ. Vật tư dùng để thực hiện dịch vụ là Product hàng hóa riêng; không miễn bước kho bắt buộc của vật tư. Cả hai loại đều bắt buộc đúng một Category. Tên enum/field chưa chốt.

### CP-Q02 — Phạm vi catalog và nguồn Product dùng chung

Category hiện có SYSTEM và MERCHANT, nhưng điều đó không tự quyết định Product cũng phải có SYSTEM. Ví dụ hai cửa hàng cùng bán một chai nước có barcode nhà sản xuất giống nhau nhưng giá, đơn vị, tình trạng kinh doanh và mã nội bộ khác nhau.

A: Product kinh doanh thuộc đúng một Merchant; nếu cần dữ liệu tham khảo hệ thống thì copy/gợi ý khi tạo, không chia sẻ bản ghi giao dịch. B: Dùng Product SYSTEM trực tiếp và có cấu hình kinh doanh riêng theo Merchant. B làm tăng yêu cầu phân biệt ownership, giá, thuế và lifecycle.

Đề xuất A cho V1. Store cùng Merchant đọc catalog chung theo scope; tồn và giao dịch riêng. Ông muốn System Product có vai trò nào, có cần ở V1 không?

**Owner trả lời CP-Q02:** Tôi đồng ý đề xuất A hệ thống có cung cấp initialProduct phục vụ gợi ý cho người dùng sử dụng người dùng chọn sẽ tạo ra bản coppy tức nghĩa tạo mới từ thẳng initialProduct theo cấu hình riêng của họ cho merchant.

**ChatGPT review CP-Q02:** Đồng ý phương án A. initialProduct là mẫu do hệ thống cung cấp, không dùng trực tiếp để bán/nhập kho cho Merchant. Khi chọn, tạo bản sao mới thuộc đúng Merchant, xác nhận Category, giá, VAT, đơn vị và cấu hình riêng; không đồng bộ ngược hoặc tự cập nhật bản sao khi mẫu đổi. ID/ownership riêng; không dùng giá/VAT mẫu như dữ liệu đã được người dùng xác nhận. Đề xuất giữ tham chiếu nguồn nếu cần truy vết, chưa chốt schema. Cần xác nhận quy tắc Category của mẫu và bản sao tại CP-R01.

### CP-Q03 — Product, Variant và đơn vị bán

Ví dụ áo cùng mẫu khác màu/size là các mặt hàng có thể khác tồn/mã/giá; thùng 24 chai và chai lẻ là quy đổi của cùng hàng hóa, không nhất thiết là hai Variant.

A: V1 Product là đơn vị kinh doanh có thể bán, mỗi biến thể quản lý như Product riêng; nhóm biến thể bổ sung khi có nhu cầu. B: Product cha và Variant bán được ngay từ đầu, mọi giao dịch định danh đúng Variant. Nếu B, quy tắc Single-Category và ownership cần xác định rõ ở cấp nào.

Đề xuất ưu tiên A nếu source hiện hữu không có Variant cần giữ; khảo sát source trước khi chọn schema. Ông cần nhóm màu/size ngay V1 hay chưa? Một sản phẩm có nhiều barcode theo quy cách đóng gói cần xử lý ra sao?

**Owner trả lời CP-Q03: Tôi dự định product không có variant á bạn cái này chắc do bạn tự đánh giá hệ thống mà quyết định chứ theo ý tôi hoặc có thể product là đại diện và khi mua lựa chọn variant hoặc mỗi biến thể người dùng cần tạo 1 product riêng vậy hệ thống sẽ gọn và đơn giản hơn**

**ChatGPT review CP-Q03:** Đồng ý không triển khai Variant riêng. Mỗi màu/size/quy cách thực sự cần quản lý như mặt hàng độc lập thì tạo Product riêng; đơn vị đóng gói quy đổi của cùng hàng hóa không phải Variant. Câu nói Product đại diện rồi chọn variant khi mua là hướng khác với quyết định không Variant; tôi hiểu ưu tiên của Owner là mỗi biến thể một Product, không thêm Product cha/Variant. Nếu có nhu cầu hiển thị nhóm tương tự sau này mới xem xét; không tạo quan hệ mới lúc này. Source hiện hữu chưa khảo sát.

### CP-Q04 — Tối thiểu dữ liệu khi tạo Product

Cô tạp hóa cần tên, Category, mã để tìm hàng và giá bán; doanh nghiệp cần thêm đơn vị, thuế, loại tài sản, tồn/lô. Không nên yêu cầu toàn bộ trường nâng cao chỉ vì tồn tại trong hệ thống.

Đề xuất: tên, đúng một Category ACTIVE hợp lệ, loại hàng hóa/dịch vụ và định danh nghiệp vụ cần thiết; đơn vị phù hợp. Giá thuộc Price & Promotion, không tự quyết định lưu chung bảng Product. Khi chức năng kho/thuế chưa áp dụng, không bắt nhập dữ liệu chuyên biệt; khi kích hoạt phải hoàn thành dữ liệu cần thiết trước giao dịch liên quan. Không tự suy VAT hoặc mặc định tài khoản kế toán.

Ông muốn trường nào bắt buộc khi tạo, trường nào có thể bổ sung? Cho phép lưu Product chưa có giá để chuẩn bị catalog hay bắt có giá trước khi tạo? Lưu ý vẫn không được thiếu Category ở bất kỳ trạng thái nào.

**Owner trả lời CP-Q04:** hệ thoogs có cơ chế tự sinh barcode đồ rồi để có thể hoạt động ngay cô cần phải nhập ngay giá mong muốn khi bán hàng nhé bạn và vẫn lưu ý VAT_Rate nhé

**ChatGPT review CP-Q04:** Đồng ý mục tiêu tạo xong có thể bán ngay: bắt buộc nhập giá bán mong muốn trong luồng tạo Product, cùng tên, Category, loại hàng/dịch vụ, đơn vị cơ sở và VAT_Rate do người dùng khai báo. SKU/Barcode theo CP-Q05, không bắt buộc. Giá có thể thuộc Price & Promotion; không mặc nhiên lưu vào Product hoặc buộc hai form riêng. Đề xuất một lần xác nhận tạo Product và giá ban đầu nhất quán; giá 0 và giá gồm/chưa gồm VAT cần chốt CP-R02. Cơ chế tự sinh mã hiện hữu do Owner báo cáo, chưa kiểm tra source.

### CP-Q05 — SKU, Barcode và mã tự sinh

Nguồn nghiên cứu đề cập Code Format Matrix. SKU nội bộ khác barcode nhà sản xuất; barcode cùng hàng hóa có thể xuất hiện ở nhiều Merchant. Barcode không nên tự sinh theo chuẩn EAN/UPC giả nếu không có quyền cấp mã hợp lệ.

Ông muốn SKU bắt buộc tự sinh mặc định, cho phép nhập tay khi tạo, hay cả hai? SKU unique trong Merchant hay phạm vi khác? Barcode có thể bỏ trống đối với dịch vụ/hàng không mã vạch? Khi dùng barcode nhà sản xuất, có cho nhiều barcode/quy cách đóng gói không? Quy tắc sinh mã do Group quản trị hay Merchant thiết lập kinh doanh riêng?

Đề xuất: mã nội bộ unique trong Merchant, tự sinh hoặc nhập khi tạo; barcode tùy chọn, kiểm tra tránh kết quả quét mơ hồ trong catalog. Không bắt xây công thức động tổng quát; bắt đầu bằng quy tắc sinh mã đơn giản có kiểm tra concurrency. Không chốt format hoặc chuẩn pháp lý khi chưa khảo sát.

**Owner trả lời CP-Q05:**  sinh mã đơn giản cho phép null né vì product có thể là dịch vụ hoặc hàng bán á vf unique chỉ nội bộ trong merchant thôi nha

**ChatGPT review CP-Q05:** Đồng ý: sinh mã đơn giản, SKU/Barcode được null cả hàng hóa và dịch vụ, giá trị có khai báo unique trong Merchant theo từng loại mã. Không dùng mã giả chuẩn EAN/UPC; mã nội bộ in/quét được phải phân biệt với mã nhà sản xuất. Product ID vẫn bắt buộc, không dùng SKU/Barcode nullable làm khóa. Cần làm rõ barcode theo đơn vị đóng gói để quét đúng quy cách; CP-R03. Không thiết kế Code Format Matrix tổng quát khi chưa cần.

### CP-Q06 — Đơn vị cơ sở và quy đổi

Ví dụ nhập 10 thùng × 24 hộp = 240 hộp; bán 1 hộp hoặc 1 thùng. Quy đổi tác động tồn, giá, barcode, chứng từ và lịch sử. Dịch vụ có thể tính theo lần, giờ hoặc gói mà không có tồn.

Ông muốn mỗi Product có một đơn vị cơ sở và nhiều đơn vị giao dịch với hệ số quy đổi riêng? Khi đã có giao dịch, cho sửa hệ số hay tạo phiên bản/quy cách mới và giữ snapshot? Có cho số lượng thập phân với hàng cân đo hoặc dịch vụ theo giờ? Đơn vị nào bắt buộc ở mô hình đơn giản?

Đề xuất một đơn vị cơ sở, quy đổi dương và nhất quán, snapshot đơn vị/hệ số tại giao dịch; không sửa ngược lịch sử. Không tự chọn precision/rounding trước khi khảo sát.

**Owner trả lời CP-Q06:** điều này không hề đơn giản và tui có liệt kê trong vấn đề thuế ở trang chủ nội dung: 

```
Xử lý mối quan hệ giữa DVT nhập kho như Thùng Bao và DVT bán lẻ/tồn kho cở sở như hộp, gói, chai.
Giải thích:
	Đơn vị tính cơ sở: gán cố định khi tạo Product ví dụ hộp hoặc gói. số lượng tồn kho trên sổ chi tiết (Mẫu s10-DN) và báo cáo thuế sẽ quy về DVT cơ sở này để đảm bảo tính nhất quán.
	Đơn vị tính nhập kho/ giao dịch: Khai báo DVT nhập như thùng kèm tỷ lệ quy đổi ví dụ 1 thùng = 24 hộp.

Giải pháp:
	Logic tự động tính toán khi nhập kho: Khi lập phiếu nhập kho (Mẫu 01-VT), người dùng nhập 10 thùng đơn giá nhập = 240.000VND/ thùng. Hệ thống sẽ tự quy đổi:
	Số lượng nhập thực tế (DVT cơ sở) = 10x24=240 hộp.
	Đơn giá vốn gốc 1 Hộp = 240.000/24 = 10.000 VNĐ/ hộp.
	Số liệu 240 hộp và đơn giá 10.000 VNĐ/hộp sẽ được đâỷ vào thẻ kho và tính giá vốn lô hàng.
	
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
	
	**Quy định hạch toán kế toán**: Căn cứ quy định kế toán, trường hợp hàng hóa mua về vừa dùng để bán vừa dùng làm nguyên vật liệu mà tại thời điểm mua chưa phân biệt được rõ ràng mục đích thì doanh nghiệp phản ánh ban đầu vào **Tài khoản 152 - Nguyên liệu, vật liệu**[2]. Hàng mua về xác định dùng làm NVL hoặc CCDC cho sản xuất kinh doanh thì ghi nhận vào TK 152 hoặc TK 153 chứ không phản ánh vào TK 156.
	
	**Giải pháp thiết kế hệ thống**:
	* Tách riêng 2 trường dữ liệu: `Category_ID` (Danh mục kinh doanh) và `Product_Type` (Loại tài sản kế toán mặc định: *156, 155, 152, 153*).
	* Cho phép tính năng **Chuyển đổi mục đích sử dụng / Xuất kho nội bộ**: Khi xuất hàng hóa (TK 156) sang quầy pha chế/chế biến, hệ thống sẽ sinh chứng từ chuyển kho/chuyển loại tài sản từ TK 156 sang TK 152 để hạch toán giá vốn chính xác.
 
```

Tương tự vậy khi thay đổi DVT chắc cũng phải có phương pháp tương tự để phân loại và ghi hóa đơn và Order cũng phải chủ động check dvt khi cộng tinh hóa đơn á

**ChatGPT review CP-Q06:** Đồng ý: đơn vị cơ sở cố định lúc tạo, đơn vị giao dịch có hệ số quy đổi; Order phải kiểm tra đơn vị, giá tương ứng, quy đổi và lưu snapshot. Ví dụ 10 thùng × 24 hộp = 240 hộp, 240.000đ/thùng = 10.000đ/hộp trước các điều chỉnh; tổng 2.400.000đ. Tách thay đổi quy cách (thùng 24 thành thùng 30) khỏi thay đổi đơn vị cơ sở (hộp thành viên), và tách cả hai khỏi chuyển mục đích tài sản. Chúng không đồng nghĩa nhau. Đề xuất không sửa hệ số đã phát sinh giao dịch, tạo quy cách mới; không sửa trực tiếp đơn vị cơ sở đã dùng. Nếu cần đổi đơn vị cơ sở, cần nghiệp vụ chuyển đổi có bằng chứng hoặc Product mới và chuyển đổi tồn theo luồng được duyệt. Xem CP-R03/R04. Giá trên hóa đơn cần giữ đơn vị giao dịch thực tế; báo cáo kho quy về đơn vị cơ sở. Mẫu biểu và quy định kế toán trong tư liệu chưa kiểm chứng pháp lý; không suy rằng mọi hóa đơn phải dùng đơn vị cơ sở.

### CP-Q07 — Hàng hóa/dịch vụ, theo dõi tồn và mục đích sử dụng

Group bật kho không có nghĩa mọi Product đều phải trừ tồn. Công sửa chữa không có lượng tồn; nhớt dùng cho bán hoặc sửa chữa có thể được theo dõi. Tư liệu nghiên cứu nêu các loại tài sản 152/153/155/156, chưa xác minh pháp lý.

Ông muốn chính sách theo dõi tồn đặt ở Product hay có thiết lập thực tế theo Store? Có cho phép hàng hóa UNTRACKED trong Group đã bật kho nếu không có nghĩa vụ bắt buộc? Loại tài sản kế toán mặc định chỉ cần khi áp dụng kế toán hay bắt khai ngay? Khi chuyển mục đích sử dụng từ bán sang nguyên liệu, có đồng ý dùng nghiệp vụ có chứng cứ thay vì sửa loại cũ rồi tính lại lịch sử?

Đề xuất tách ba trục: hàng hóa/dịch vụ, theo dõi tồn, mục đích tài sản. Dịch vụ không phát sinh tồn; vật tư thực dùng theo dõi riêng. Tồn đầu kỳ, chuyển mục đích, lô/valuation chốt ở TL-05 và TL-08; không chốt mã tài khoản hoặc luật tại đây.

**Owner trả lời CP-Q07:Tôi duyệt đề xuất của bạn.**

**ChatGPT review CP-Q07:** Đồng ý ba trục độc lập: loại hàng hóa/dịch vụ, chính sách theo dõi tồn, loại tài sản mặc định/mục đích thực tế. Chuyển mục đích sử dụng có chứng cứ, không sửa ngược lịch sử. Dịch vụ không tự phát sinh tồn; vật tư dùng theo dõi riêng. Owner đã duyệt định hướng nhưng vị trí đặt tracking Product/Store, khả năng UNTRACKED khi kho bật, thời điểm bắt buộc khai loại tài sản vẫn chưa được trả lời cụ thể; đề xuất chốt CP-R05. Không áp mã tài khoản 152/153/155/156 như luật đã xác minh.

### CP-Q08 — VAT và dữ liệu pháp lý theo chức năng

Nguồn nghiên cứu có đề xuất VAT theo SKU và UI tính thuế, nhưng mức thuế/hiệu lực, phương pháp thuế và đối tượng áp dụng chưa được kiểm chứng. Giá/thuế lịch sử không được tính lại theo master hiện tại.

Ông muốn chỉ yêu cầu cấu hình thuế khi chức năng/đối tượng thực sự cần, hay yêu cầu chọn ngay khi tạo mọi Product? Người có quyền khai báo và xác nhận, backend kiểm tra tính hợp lệ và tính lại tại giao dịch, UI chỉ hỗ trợ hiển thị — ông đồng ý không? Khi thay đổi chính sách thuế, cần giữ dữ liệu lịch sử và hiệu lực theo thời gian hay xử lý theo cách khác?

Đề xuất không tự đoán VAT từ Category; trường chưa xác định không đồng nghĩa thuế suất 0%; chặn nghiệp vụ bắt buộc thuế nếu thiếu dữ liệu. Chi tiết mức, phương pháp, hiệu lực và hóa đơn chốt sau nghiên cứu chính thống tại TL-08.

**Owner trả lời CP-Q08:** Chào bạn người dùng phải chọn product và cấu hình VAT_rate ngya khi tạo product hệ thống khong  đươc tự suy diễn nhé

**ChatGPT review CP-Q08:** Đồng ý bắt buộc người dùng khai VAT_Rate khi tạo Product, kể cả khi tạo từ mẫu, không tự suy VAT từ Category hoặc initialProduct. Backend kiểm tra và tính lại số tiền áp dụng khi giao dịch; UI chỉ hiển thị. Không đồng nhất trường VAT đã khai với nghĩa vụ tính/nộp VAT của chủ thể; cần giữ phân loại thuế, hiệu lực và snapshot giao dịch. Các giá trị 0/5/8/10/KCT/KKKNT và phương pháp thuế trong nguồn chưa được xác minh; không chốt enum pháp lý tại đây. CP-R02 làm rõ giá gồm/chưa gồm thuế, TL-08 xác minh quy tắc thuế.

### CP-Q09 — Vòng đời Product và ảnh hưởng khi ngừng

Product đang được sử dụng có thể còn tồn, Order chưa hoàn tất, công nợ, phiếu kho hoặc chứng từ lịch sử. Ngừng bán không đồng nghĩa xóa Product hoặc bỏ khả năng xử lý nghĩa vụ.

Ông muốn cho ngừng bán ngay nhưng vẫn xử lý nghiệp vụ lịch sử hợp lệ, hay chặn INACTIVE khi còn tồn/nghĩa vụ nhất định? Có cần phân biệt ngừng bán và ngừng toàn bộ nghiệp vụ Product? Khi kích hoạt lại phải kiểm tra Category ACTIVE, scope, readiness và dữ liệu bắt buộc hiện hành. Không tự cascade Category hoặc sửa giao dịch đã chốt.

Đề xuất V1 không hard delete Product đã có giao dịch; ngừng tạo giao dịch bán mới, giữ nghĩa vụ và dữ liệu lịch sử; điều kiện chặn cụ thể phải chốt cùng Stock/Order. Không tạo thêm trạng thái nếu chưa cần.

**Owner trả lời CP-Q09:** chào bạn tôi thấy việc chuyển trạng thái inactive và active khác với ngừng bán á mọt prodcut có thể tạm ngưng inactive nhưng trạng thái bán hay ngưng bán là bắt buộc phải theo kỳ hoặc quý hoặc sau khi xử lý hết nghiệp vụ hợp lệ nhé

**ChatGPT review CP-Q09:** Đồng ý phân biệt trạng thái hoạt động kỹ thuật/master data với trạng thái kinh doanh bán hàng. Cần xác định hậu quả từng trạng thái và điều kiện ngừng bán: ACTIVE/INACTIVE tạm thời không đồng nghĩa kết thúc kinh doanh; không được dùng INACTIVE để lách nghĩa vụ hoặc bỏ mốc ngừng bán đã duyệt. Owner nêu theo kỳ/quý hoặc xử lý hết nghiệp vụ hợp lệ; chưa rõ đây là lựa chọn thay thế, điều kiện đồng thời hay kỳ do doanh nghiệp tự chọn. CP-R06 làm rõ; không tự coi mốc quý là quy định pháp luật. Không xóa Product có lịch sử, không cascade Category; kích hoạt lại kiểm tra Category/scope/readiness.

## 4. Kết luận và tiêu chí nghiệm thu

### Kết quả review

Đã thống nhất: Product chung cho hàng hóa/dịch vụ, không Variant riêng, initialProduct chỉ gợi ý/copy thành Product Merchant, đúng một Category, giá bán nhập ngay khi tạo, SKU/Barcode nullable và unique nội bộ Merchant, VAT_Rate bắt buộc do người dùng khai báo, đơn vị cơ sở cố định và quy đổi giao dịch, tách tracking/mục đích tài sản, phân biệt ACTIVE/INACTIVE và trạng thái bán. Các chi tiết dưới đây cần xác nhận để tránh Agent suy diễn. Không chốt schema hay luật thuế tại TL-03.

### CP-R01 — Category khi tạo Product từ initialProduct

Ví dụ mẫu hệ thống có danh mục Điện tử, Merchant muốn đưa bản sao vào danh mục Phụ tùng riêng. Đề xuất initialProduct có Category SYSTEM hợp lệ nếu chính nó là Product trong catalog hệ thống; bản sao Merchant bắt buộc người dùng xác nhận đúng một Category ACTIVE hợp lệ (SYSTEM hoặc thuộc Merchant), không tự gán Category ngoài scope. Không sao chép ownership/assignment gốc; tạo assignment mới cùng transaction. Người dùng xác nhận giá và VAT của bản sao, không tự lấy VAT mẫu làm quyết định. Ông đồng ý không? Cách biểu diễn initialProduct trong cùng hay khác bảng chờ khảo sát.

**Owner trả lời CP-R01:** Chào bạn quy tắc như thế này hệ thống cần đảm bảo cập nhật VAT_rate mới do nhà nước ban hành kịp thời người dùng khoog thể tự điền VAT_rate của riêng mình đồng thời 

**ChatGPT review CP-R01:** Owner làm rõ hệ thống quản lý danh mục VAT hợp lệ, cập nhật theo văn bản và thời gian hiệu lực; người dùng chọn chứ không nhập rate tự do. Quyết định được giao ChatGPT: initialProduct chỉ gợi ý, người dùng xác nhận Category ACTIVE hợp lệ cho bản sao Merchant; có thể dùng Category SYSTEM hoặc riêng Merchant, không sao chép assignment/ownership; xác nhận giá trước VAT, đơn vị, VAT từ danh mục hợp lệ; tạo mới Product và link trong transaction nhất quán. Mẫu hệ thống nếu là Product thực sự thì có đúng một Category SYSTEM hợp lệ; không tự chốt cùng/khác bảng. Không phụ thuộc vòng đời mẫu sau copy. Phân biệt quyết định Owner với thiết kế được ủy quyền.

### CP-R02 — Giá bán ban đầu và VAT

Đề xuất một lần xác nhận tạo Product và giá bán ban đầu nhất quán, Price & Promotion sở hữu giá nếu phù hợp source. Người dùng nhập giá mong muốn; không suy giá từ kho nếu chưa có. Cần chốt: giá nhập trên form mặc định là giá khách trả đã gồm VAT (khi áp dụng), hay giá trước VAT, hay cho người dùng chọn cách nhập theo cấu hình kinh doanh? Có cho giá 0 khi thực sự là dịch vụ miễn phí/hàng tặng, hay bắt buộc giá lớn hơn 0 lúc tạo và hàng tặng xử lý qua Promotion? Không coi VAT_Rate bắt buộc là mọi chủ thể đều tính VAT giống nhau. Chi tiết tính thuế chốt ở TL-08, giá ở TL-04.

**Owner trả lời CP-R02:** Giá người dugf nhập là giá trước VAT và không được nhập giá bằng 0 cho hàng tặng hàng tặng dược tính theo promotion

**ChatGPT review CP-R02:** APPROVED: giá nhập là giá trước VAT, lớn hơn 0; hàng tặng xử lý qua Promotion. Thay đề xuất giá nhập đã gồm thuế ở tư liệu cũ; POS hiển thị tổng khách trả theo phương pháp thuế áp dụng. Không tự cộng margin vào giá đã xác nhận. Giá niêm yết/pricebook và thuế giao dịch lưu bằng chứng, không tính lại lịch sử. Quy tắc thuế cụ thể cần xác minh chính thức.

### CP-R03 — Quy cách giao dịch, giá và barcode

Ví dụ Product nước suối có đơn vị cơ sở chai, quy cách thùng 24 chai. Nhập 10 thùng giá 240.000đ/thùng: tồn tăng 240 chai, tổng 2.400.000đ, giá gốc quy đổi 10.000đ/chai trước điều chỉnh. Bán 1 thùng không nhất thiết bằng 24 lần giá bán lẻ nếu có giá thùng riêng. Order lưu đơn vị giao dịch, số lượng, hệ số, giá và dữ liệu thuế đã xác nhận; Inventory dùng lượng cơ sở; hóa đơn dùng đơn vị giao dịch phù hợp.

Đề xuất: mỗi Product một đơn vị cơ sở, thêm nhiều quy cách quy đổi dương; barcode nếu có gắn với đúng đơn vị/quy cách để quét không nhầm chai và thùng; giá từng đơn vị do Price & Promotion xử lý; hàng cân đo/dịch vụ theo giờ cho số lượng thập phân khi nghiệp vụ phù hợp. Không bắt nhập mã cho từng đơn vị; không tạo Variant chỉ vì quy đổi. Ông đồng ý? Có cần hỗ trợ nhiều barcode cho cùng một quy cách ngay V1 hay chỉ một barcode tùy chọn mỗi quy cách?

**Owner trả lời CP-R03:** Tôi đồng ý khoog cần nhiều barcode cho cùng 1 quy cách 

**ChatGPT review CP-R03:** APPROVED: một barcode tùy chọn mỗi quy cách, quy đổi dương, số lượng thập phân khi phù hợp; không Variant chỉ vì quy đổi. Barcode có giá trị unique trong Merchant để quét không mơ hồ; SKU nullable, ID kỹ thuật bắt buộc. Đơn vị cơ sở và đơn vị giao dịch được phân biệt; giá từng quy cách thuộc Pricing.

### CP-R04 — Thay đổi đơn vị tính sau khi đã có giao dịch

Tách hai trường hợp:

A. Thùng 24 hộp đổi thành thùng 30 hộp: giữ đơn vị cơ sở hộp, tạo quy cách mới; ngừng dùng quy cách cũ cho giao dịch mới nhưng giữ snapshot cũ. Không nhân lại tồn hoặc hóa đơn lịch sử.

B. Đơn vị cơ sở hộp đổi thành viên: ảnh hưởng toàn bộ lượng tồn, giá vốn, quy đổi và báo cáo. Đề xuất không sửa trực tiếp nếu đã phát sinh giao dịch. Nếu thực sự cần, tạo Product mới hoặc nghiệp vụ chuyển đổi có chứng từ và đối soát, giữ tổng giá trị và truy vết; phân tích chi tiết tại TL-05/TL-08. Trước khi có giao dịch, có thể sửa nếu kiểm tra không còn dữ liệu phụ thuộc.

Ông đồng ý hai nguyên tắc này không? Hay muốn đơn vị cơ sở bất biến tuyệt đối từ khi tạo, kể cả chưa phát sinh giao dịch? Không tự coi thay đổi DVT là chuyển loại tài sản.

**Owner trả lời CP-R04: ta sẽ tính theo LOT nhé ní không có cái lí nào nhập kho thùng 24 chai chưa bán hêt tự nhiên nó lòi thêm 6 chai thành 30 chại được nên phân phối theo lô sản phẩm này nhập 24 chai lô này khi bán hết lô này cập nhật lên 30 chai và thay đổi giá cho phù hợp theo lô nhé, và để truy vế chỉ cần biết thời điểm giao dịch lô hàng thời điểm đó là có thể truy xuất được mã sản phảm vẫn còn có lịch sử lô hàng vẫn còn đó truy suát từ lô là có thể hiểu cách tính lý do giá thay đổi mà**

**ChatGPT review CP-R04:** APPROVED định hướng theo LOT: thùng 24 không tự biến thành thùng 30; giữ số lượng, hệ số và bằng chứng lô gốc. Khi chuyển quy cách đang bán sau khi hết lô/quy cách cũ, cập nhật giá niêm yết đã xác nhận và thời điểm hiệu lực. Thiết kế được giao ChatGPT: nếu hai quy cách cùng tồn, không tự trộn hoặc tính 30 cho hàng 24; giữ mã/quy cách giao dịch rõ ràng, hoặc chặn kích hoạt quy cách mới tại phạm vi chưa xử lý xong cũ. Order lưu snapshot và tham chiếu allocation/lot thực tế khi theo dõi lô; timestamp một mình không đủ nếu nhiều lô cùng lúc. Giá bán không tự phụ thuộc đơn giá nhập của lô ngẫu nhiên; bảo toàn niêm yết, giá vốn và lịch sử. Với UNTRACKED không tạo lô giả; phiên bản quy cách có hiệu lực giữ lịch sử. Đơn vị cơ sở cố định; không sửa trực tiếp sau phát sinh. Đổi đơn vị cơ sở cần quy trình chuyển đổi hoặc Product mới, phân tích Stock/Accounting.

### CP-R05 — Tracking và loại tài sản khi mở rộng chức năng

Đề xuất chính sách theo dõi tồn thuộc Product trong catalog Merchant (UNTRACKED/QUANTITY_TRACKED/LOT_TRACKED theo định hướng hiện hữu, chưa xác minh source); số lượng, lô, tồn đầu kỳ và readiness ở Store. Group bật kho nhưng Product hàng hóa có thể UNTRACKED nếu nghiệp vụ/pháp luật cho phép; dịch vụ không theo dõi tồn. Không cho Store tự bỏ tracking bắt buộc. Loại tài sản mặc định chỉ yêu cầu khi nghiệp vụ kế toán/kho cần; chuyển mục đích sử dụng có chứng cứ, không sửa lịch sử. Ông đồng ý phạm vi này hay cần từng Store lựa chọn tracking khác nhau? Không chốt thuật toán hoặc tài khoản kế toán ở đây.

**Owner trả lời CP-R05:** Chào ní từ đầu đã nói các thành phần con mặc định tuận thủ group group thì tuân thủ hệ thống không có chuyện store có lối đi rieng nhé và các quy định về thuế đây: 

category - product - price & promotion - inventory
==> 1\. Phân hệ Quản lý Danh mục & Sản phẩm (Category & Product Management)
=====> Yêu cầu về thuế:
Hệ thống quản lý sản phẩm cần bám sát yêu cầu phân loại tài sản và kê khai thuế:

- 1 **Cấu trúc phân loại tài khoản kế toán**: Cho phép phân loại sản phẩm theo đúng thuộc tính kế toán quản trị: *Hàng hóa (TK 156)*, *Thành phẩm (TK 155)*, *Nguyên vật liệu (TK 152)* hoặc *Công cụ dụng cụ (TK 153)*[2][3].
- 2 **Mã định danh (SKU / Barcode / Mã số)**: Mỗi sản phẩm/biến thể phải có mã duy nhất để truy xuất dữ liệu xuyên suốt từ hóa đơn, kho đến sổ kế toán chi tiết[4][5].
- 3 **Cấu hình Thuế suất Thuế GTGT đính kèm SKU**: Mỗi mã sản phẩm cần được gán cố định mức thuế suất Thuế GTGT tương ứng (0%, 5%, 8%, 10%, Không chịu thuế, Kê khai không nộp thuế)[6][7]. Việc này giúp máy tính tiền/POS tự động xuất hóa đơn điện tử đúng thuế suất.
- 4 **Quản lý Đơn vị tính (DVT) & Quy đổi DVT**: Cho phép lập DVT nhập (ví dụ: Thùng/Bao) và DVT bán lẻ (ví dụ: Hộp/Gói) kèm tỷ lệ quy đổi để hệ thống tự động tính toán khi nhập/xuất kho.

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

==> Vấn đề 2:
về product hiện đã triển khai đúng có SKU Barcode và mã số nhưng chưa có tính năng tự động sinh những mà này.
Giải pháp: Cấu hình quy tắc sinh mã (Code Format Matrix) Cho phép Admin là chủ của hệ thống cấu hình công thức sinh mã SKU tự động,
ví dụ: SKU = Tiền tố Loại hàng (HH/TP/NVL) + Mã Category + Số thứ tự tự tăng (00001, 00002...).
Luồng vận hành trên Form tạo Product:
* Hệ thống cung cấp nút tích chọn: **[x] Tự động sinh mã SKU / Barcode**.
* Nếu sản phẩm đã có mã vạch nhà sản xuất (mã EAN-13, UPC), người dùng bỏ tích và dùng máy quét / nhập tay mã Barcode sẵn có.

==> Vấn đề 3:
Phần cấu hình thuế suất thuế GTGT đính kèm SKU ta cần bổ sung thêm một trường nũa dùng để đánh giấu phần thuế GTGT tương ứng 0% 5% 8% 10% không chịu thuế và kê khai không nộp thuế kèm theo Product và người dùng sẽ phải tự điền các phần này khi tạo sản phẩm hệ thống không chịu trách nhiệm tự sinh phần này và phần tính những giá trị này cho order sẽ được UI tự tính.
Giải pháp:
Thêm trường dữ liệu VAT_Rate: nằm trong master data của sản phẩm với các giá trị cố định:
* `0%`
* `5%`
* `8%` (Giảm thuế theo chính sách từng kỳ)
* `10%` (Thuế suất chuẩn)
* `KCT` (Không chịu thuế GTGT)
* `KKKNT` (Kê khai, tính nộp thuế GTGT theo phương pháp trực tiếp / Kê khai không nộp thuế)

```
	Trách nhiệm người dùng: Người dùng (Kế toán/ chủ cửa hàng) phải tự chọn mức thuế suất đúng theo danh mục bảng hàng hóa chịu thuế của Luật thuế GTGT khi khai báo sản phẩm. hệ thống không tự đóan thuế suất.
	Xử lý của UI/Pos khi lên đơn hàng:
		Khi chọn SKU vào đơn hàng, UI/POS tự động lấy VAT_Rate của SKU đó để tính:
Tiền thuế GTGT line-item = Thành tiền chưa thuế x VAT_Rate
		Cho phép hiển thị trên hóa đơn/màn hình bán hàng đầy đủ: Giá trước thuế, Tiền thuế GTGT, và Tổng giá thanh toán.
```

==> Vấn đề 4:
Xử lý mối quan hệ giữa DVT nhập kho như Thùng Bao và DVT bán lẻ/tồn kho cở sở như hộp, gói, chai.
Giải thích:
Đơn vị tính cơ sở: gán cố định khi tạo Product ví dụ hộp hoặc gói. số lượng tồn kho trên sổ chi tiết (Mẫu s10-DN) và báo cáo thuế sẽ quy về DVT cơ sở này để đảm bảo tính nhất quán.
Đơn vị tính nhập kho/ giao dịch: Khai báo DVT nhập như thùng kèm tỷ lệ quy đổi ví dụ 1 thùng = 24 hộp.

```
Giải pháp:
	Logic tự động tính toán khi nhập kho: Khi lập phiếu nhập kho (Mẫu 01-VT), người dùng nhập 10 thùng đơn giá nhập = 240.000VND/ thùng. Hệ thống sẽ tự quy đổi:
	Số lượng nhập thực tế (DVT cơ sở) = 10x24=240 hộp.
	Đơn giá vốn gốc 1 Hộp = 240.000/24 = 10.000 VNĐ/ hộp.
	Số liệu 240 hộp và đơn giá 10.000 VNĐ/hộp sẽ được đâỷ vào thẻ kho và tính giá vốn lô hàng.
```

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
3. Xung đột giá bán giữa các lô hàng tồn kho:
Theo quy định kế toán hàng tồn kho đưcọ theo dõi chi tiết theo từng lô nhập.
- Giả sử lô A nhập tháng trước giá 100.00VND Công margin 20k ban 120k
- Lô B mới nhập tuần này giá 110k cộng margin 20k ban 130k
-> Kết quả tại pos khách hàng 2 mua sản phẩm từ lô A trả 120k, khách hàng B lấy đúng sản phẩm đó trên cùng 1 kệ nhưng rơi vào lô B phải trả 130k việc 2 khách mua cùng một mặt hàng tại cùng một cửa hàng với 2 giá khác nhau sẽ gây ra ranh cãi nghiệm trọng tại quầy pos.
4. Rủi ro khi bán àng âm kho hoặc chưa kịp nhập chứng từ: Trong thực tế bán lẻ của SME rất hay xảy ra trường hợp hàng đã về đến cửa hàng và bán ngay cho khách, nhưng nhân viên kho chưa kịp làm phiếu nhập kho (Mẫu 03-VT) vào hệ thống. Vấn đề này là do tôi gợi ý chỉ tính giá gốc từ phiếu nhập kho
5. Góc nhìn hóa đơn điện tử & kế toán: Về mặt pháp lý và hóa đơn GTGT cơ quan thuế quy định hóa đơn phải thể hiện đơn giá bán chưa tính thuế, tiền thuế GTGT và tổng tiền thanh toán. Thuế và kế toán không quan tâm giá bán đó được tính từ giá nhập cộng bao nhiêu margin, họ chỉ căn cứ và giá bán niêm yết đã thỏa thuận với khách hàng,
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
3. Cập nhật bảng giá: Mức giá sau khi chốt ở bước nhập kho sẽ được cập nhật làm giá bán niêm yết chính thức của SKU đó.
4. Hiển thị tại POS & hóa đơn:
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
2. Quản lý trnajg thái và hồ sơ pháp lý.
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

==> 4\. Phân hệ Quản lý Kho hàng & Tồn kho theo Lô (Inventory & Batch Management)
======> YÊU CẦU VỀ Thế
Kế toán hàng tồn kho yêu cầu phải theo dõi đồng thời cả **số lượng và giá trị** theo từng mặt hàng, từng số lô và từng kho quản lý[16][17]:

- **Quản lý Chi tiết theo Lô (Lot/Batch) & Hạn sử dụng (Exp Date)**:
    - Mỗi lô hàng nhập về phải lưu trữ thông tin: *Số lô, Ngày sản xuất, Hạn sử dụng, Đơn giá nhập gốc*.
    - Cho phép cảnh báo lô hàng sắp hết hạn để ưu tiên xuất kho hoặc chạy khuyến mại.
- **Phương pháp tính giá xuất kho linh hoạt**: Hệ thống cần cung cấp các thuật toán tính giá xuất kho chuẩn quy định tại Thông tư 99/2025/TT-BTC để doanh nghiệp lựa chọn nhất quán giữa các kỳ[13][16]:
    1. *Thực tế đích danh theo lô* (áp dụng cho hàng giá trị cao, dễ định danh)[18].
    2. *Nhập trước - Xuất trước (FIFO)* (lô nhập trước xuất trước)[19].
    3. *Bình quân gia quyền* (tính sau mỗi lần nhập hoặc bình quân cuối kỳ)[18].
- **Bộ chứng từ kho điện tử chuẩn mực**:
    - **Phiếu nhập kho (Mẫu 01-VT)**: Chi tiết mã hàng, số lô, số lượng chứng từ, số lượng thực nhập, đơn giá và thành tiền[4].
    - **Phiếu xuất kho (Mẫu 02-VT)**: Ghi nhận số lô xuất, lý do xuất (bán hàng, chuyển kho, xuất quà tặng)[8].
    - **Biên bản kiểm kê kho (Mẫu 05-VT)**: Cho phép đối soát số liệu tồn sổ sách với tồn thực tế, tự động lập bút toán xử lý thừa/thiếu[20].
    ===> **Gợi ý triển khai kỹ thuật**:
- **Chứng từ điện tử**: Mọi chứng từ xuất/nhập kho, phiếu thu/chi, hóa đơn tạo ra từ phần mềm phải đáp ứng tính vẹn toàn dữ liệu và có chữ ký/nhận diện người lập theo quy định chứng từ điện tử tại Điều 17 Luật Kế toán[1].
- **Cơ chế khóa sổ kỳ kế toán**: Cần có tính năng "Khóa sổ" theo tháng/quý để ngăn chặn sửa đổi dữ liệu kho và doanh thu của các kỳ đã nộp báo cáo thuế.
===> Phân tích chi tiết phân hệ 4 Góc nhìn pháp lý:
Quản lý hàng tồn kho cho doanh nghiệp bán lẻ/SME đòi hỏi phải theo dõi song song cả **số lượng hiện vật** và **giá trị tiền tệ** trên từng kho và từng số lô nhập
A. Quản lý Chi tiết theo Lô (Lot/Batch) & Hạn sử dụng (Exp Date)
**Cấu trúc dữ liệu lô hàng (** **Inventory\_Batch** **)**: Mỗi lô nhập về lưu giữ 4 thông tin nòng cốt: *Số Lot/Batch*, *Ngày sản xuất (MFG)*, *Hạn sử dụng (EXP)*, và *Đơn giá nhập gốc*.
**Logic xuất kho FEFO (First Expired, First Out - Hàng hết hạn trước xuất trước)**:
* Bên cạnh thuật toán tính giá xuất kho, hệ thống POS/Kho cần cài đặt cơ chế gợi ý **FEFO**: Khi nhân viên chọn bán một SKU, hệ thống tự động ưu tiên gắp lô có hạn sử dụng gần nhất ra xuất trước.
* **Cảnh báo cận hạn (Expiry Alert Engine)**: Cho phép thiết lập ngưỡng cảnh báo (ví dụ: trước 30/60/90 ngày tùy nhóm hàng). Khi lô hàng chạm ngưỡng này, hệ thống tự động đề xuất đưa lô đó vào chương trình **Khuyến mại/Xả hàng** (Phân hệ 3).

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
C. #### Bộ chứng từ Kho Điện tử Chuẩn mực (Phụ lục I Thông tư 99/2025/TT-BTC)
Hệ thống phải tự động kết xuất các biểu mẫu chứng từ kho theo đúng quy định[5]:
* **Phiếu nhập kho (Mẫu 01-VT)**: Xác nhận số lượng thực nhập, mã lô, đơn giá và thành tiền[6]. Được lập khi mua hàng ngoài, hàng tự sản xuất, hoặc hàng thừa khi kiểm kê[7].

```
* **Phiếu xuất kho (Mẫu 02-VT)**: Ghi nhận số lượng thực xuất, lý do xuất (xuất bán, xuất chuyển kho nội bộ, xuất quà tặng khuyến mại)[1].

* **Biên bản tổng hợp kiểm kê (Mẫu 05-VT)**: Đối soát số liệu tồn sổ sách với số lượng thực tế kiểm kê[11][12]. Tự động phân loại hàng tốt 100%, hàng kém phẩm chất, hàng mất phẩm chất[11][12] và lập bút toán xử lý chênh lệch thừa/thiếu.
```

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

### 📜 2. Phân hệ Modular Document (Quản lý Chứng từ Điện tử & Lưu trữ Vẹn toàn)

Phân hệ này chịu trách nhiệm quản lý **mẫu biểu chứng từ** và đảm bảo **tính pháp lý, không thể can thiệp/chỉnh sửa** của dữ liệu sau khi khởi tạo.

#### a. Quản lý Mẫu phiếu & Cấu hình Chứng từ (Template Engine)

- **Kho Mẫu phiếu chuẩn**: Lưu trữ sẵn các mẫu chứng từ kế toán theo quy định tại Phụ lục I Thông tư 99/2025/TT-BTC:
    - *Mẫu 01-VT*: Phiếu nhập kho.
    - *Mẫu 02-VT*: Phiếu xuất kho.
    - *Mẫu 01-TT*: Phiếu thu.
    - *Mẫu 02-TT*: Phiếu chi.
    - *Mẫu 05-VT*: Biên bản kiểm kê kho.
- **Cho phép tùy biến mẫu (Customization)**: Cho phép doanh nghiệp thêm logo, địa chỉ, bổ sung các trường thông tin quản trị nội bộ nhưng vẫn giữ nguyên các nội dung bắt buộc theo Điều 16 Luật Kế toán.

#### b. Bảo vệ tính Vẹn toàn & Chống sửa đổi (Immutability & Encryption)

Căn cứ Điều 17 Luật Kế toán, chứng từ điện tử phải được **mã hóa, bảo đảm tính bảo mật và bảo toàn dữ liệu trong suốt quá trình sử dụng và lưu trữ**.

- **Cơ chế Mã hóa & Sinh mã Băm (Digital Hash & Cryptography)**:
    - Khi một phiếu (ví dụ: Phiếu xuất kho) được xác nhận phát sinh từ POS/Kho, hệ thống sẽ đóng gói dữ liệu JSON của phiếu đó và tính toán một mã băm **Hash (SHA-256)** kèm **Timestamp (Dấu thời gian)** và **User_ID (Định danh người lập)**.
    - Chuỗi mã băm Hash này được lưu cố định vào cơ sở dữ liệu cùng với chứng từ.
- **Nguyên tắc "Write-Once-Read-Many" (Không được chỉnh sửa)**:
    - Sau khi phiếu đã được phát hành/duyệt, hệ thống khóa quyền `UPDATE` và `DELETE` trên bảng dữ liệu chứng từ.
    - Mỗi khi hiển thị hoặc trích xuất phiếu, hệ thống tự động chạy lại thuật toán Hash để đối soát. Nếu có bất kỳ sự can thiệp trực tiếp nào vào Database, mã Hash sẽ bị sai lệch và hệ thống bật cảnh báo *"Chứng từ đã bị can thiệp trái phép"*.
- **Xử lý Sai sót/Điều chỉnh**: Khi muốn sửa đổi một phiếu đã lập, hệ thống không cho phép sửa trực tiếp phiếu cũ mà bắt buộc người dùng phải lập **Phiếu điều chỉnh** hoặc **Phiếu hủy** mới có tham chiếu link tới ID của phiếu cũ để bảo đảm tính minh bạch khi cơ quan Thuế kiểm tra.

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

Từ cái đống này tôi nghĩ ông có thể tự mình phân tích triển khia toàn bộ hệ thống mà không cần hỏi lại tôi luôn

**ChatGPT review CP-R05:** APPROVED: cấp dưới tuân Group, Group tuân quy tắc hệ thống; Store không tự override tracking/capability. Thiết kế được giao: chính sách tracking của Product theo cấu hình chung và quy tắc hệ thống; Store sở hữu số lượng/lô/readiness, không tự chọn lối đi khác. Tách goods/service, tracking, loại tài sản; loại tài sản theo yêu cầu nghiệp vụ kế toán/kho, không ép dịch vụ thành hàng tồn. Chuyển mục đích có chứng cứ. Tài liệu Owner cung cấp là nguồn yêu cầu, cần kiểm chứng luật trước hardcode. Owner giao ChatGPT tự phân tích các module còn lại theo Simple & Advanced, không hỏi lại từng chi tiết.

### CP-R06 — ACTIVE/INACTIVE và ngừng bán

Ví dụ Product nhớt đang có tồn, Order đã đặt và chưa giao. Tạm INACTIVE để xử lý lỗi dữ liệu khác với quyết định ngừng kinh doanh mặt hàng từ ngày hiệu lực.

Đề xuất: trạng thái ACTIVE/INACTIVE quản lý khả dụng tạm thời của master; INACTIVE chặn giao dịch bán mới, không xóa hoặc bỏ nghĩa vụ đã phát sinh. Trạng thái bán/ngừng bán quản lý quyết định kinh doanh có hiệu lực; ngừng bán phải kiểm tra ảnh hưởng và điều kiện Owner yêu cầu, không tự cascade hoặc xóa tồn. Hai trạng thái khác nhau về lý do và khả năng kích hoạt lại, nhưng cả hai không cho bypass nghĩa vụ. Cần ông xác định: (1) INACTIVE tạm thời chặn những thao tác nào, ngoài tạo Order mới? (2) ngừng bán phải đợi hết kỳ/quý VÀ hết nghĩa vụ, hay chỉ cần hết nghĩa vụ hợp lệ là có thể ngừng giữa kỳ? (3) kỳ/quý do doanh nghiệp chọn hay chỉ áp dụng cho nghiệp vụ có quy định cụ thể? (4) còn tồn nhưng không còn đơn/công nợ thì có được ngừng bán và xử lý tồn theo nghiệp vụ riêng không? Không giả định luật bắt ngừng bán theo quý. Chốt nguyên tắc trước, chi tiết xử lý tồn và Order ở TL-05/06.

**Owner trả lời CP-R06:** kỳ quý tuân theo luật kế toán nhé và inactive chỉ tạm thời không hiển thị lên màn hình pos không thể bán được nữa còn đơn hàng đã lên hoặc lên trạng thái giao gì đó vẫn hoạt động bình thường và trước khi dừng bán phải inactive nhé

**ChatGPT review CP-R06:** APPROVED: INACTIVE tạm ẩn khỏi POS và chặn bán mới, Order đã tạo/đang giao tiếp tục xử lý hợp lệ; phải INACTIVE trước khi ngừng kinh doanh. Ngừng kinh doanh kiểm tra nghĩa vụ và kỳ áp dụng theo luật kế toán. Thiết kế được giao: tách trạng thái master và trạng thái kinh doanh; chặn nếu còn nghĩa vụ ngăn ngừng, xử lý tồn theo chứng từ; không tự áp bắt buộc quý cho mọi Product nếu không có căn cứ. Giữ lịch sử, không xóa hoặc bypass; kỳ khóa không sửa đè. Kiểm tra Category ACTIVE khi tái kích hoạt. Thời điểm cụ thể đối chiếu quy định chính thức.

Owner yêu cầu ngừng hỏi từng chi tiết và ủy quyền thiết kế tiếp theo. TL-03 đóng thảo luận; các quyết định Owner và thiết kế do ChatGPT chọn được phân biệt ở phần review. Tiếp tục tích hợp vào Modular/UC gốc, không tạo đặc tả song song. Chưa xác minh source hoặc luật; không coi phương án kỹ thuật là đã triển khai.

## 5. Checklist

- [x]  Owner trả lời CP-Q01–09.
- [x]  ChatGPT review và hỏi bổ sung nếu cần.
- [x]  Owner yêu cầu kết thúc vòng hỏi đáp và chủ động thiết kế tiếp.
- [ ]  Sửa trực tiếp Modular/UC gốc, bổ sung UC mới nếu thiếu; ghi nguồn truy vết.
- [ ]  Phân tích Price & Promotion và các module còn lại theo chế độ thiết kế chủ động; ghi quyết định và nguồn, không mở vòng câu hỏi mặc định.

Chưa sửa source, chưa khảo sát schema hoặc xác minh pháp luật.