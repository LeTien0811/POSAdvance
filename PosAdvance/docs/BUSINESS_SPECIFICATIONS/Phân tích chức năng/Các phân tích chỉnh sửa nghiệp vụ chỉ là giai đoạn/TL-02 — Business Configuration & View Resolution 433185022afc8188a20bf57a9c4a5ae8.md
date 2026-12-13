# TL-02 — Business Configuration & View Resolution

## CLOSED → PROMOTED — 12/12/2026

Owner xác nhận biên soạn sau khi chốt CFG-R05. Đã đưa các quyết định vào [00 — Business Architecture & Configuration Foundation](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/00%20%E2%80%94%20Business%20Architecture%20&%20Configuration%20Foundat%20433185022afc8177b829cebdc829d231.md), đặc biệt mục 3–11. Group duy nhất Capability; setup theo chức năng; không khóa toàn bộ tổ chức; View/Action; thay đổi quyền khi INACTIVE. Bản biên soạn chờ Owner rà soát, chưa triển khai. Giữ nguyên lịch sử phản biện bên dưới.

<aside>
💬

**PROMOTED — Đã chốt toàn bộ câu hỏi và xác nhận bổ sung.** Owner đã yêu cầu biên soạn. Tiếp nối [TL-01 — Setup Wizard và khởi tạo cấu trúc kinh doanh](TL-01%20%E2%80%94%20Setup%20Wizard%20v%C3%A0%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20c%E1%BA%A5u%20tr%C3%BAc%20kinh%20doa%20433185022afc8196b2ccd8d64cbf4a79.md) đã CLOSED. Chỉ thảo luận những vấn đề chưa chốt; không thiết kế Plugin Engine hay làm lại RBAC.

</aside>

## 1. Mục tiêu và phạm vi

Xác định cách Group, Merchant, Store lưu và sử dụng cấu hình chức năng; cách thay đổi cấu hình an toàn; cách kết hợp quyền và cấu hình để UI hiển thị đúng chức năng. Tạo một cơ chế đủ đơn giản để cô tạp hóa bán hàng hoặc thu chi ngay, đồng thời đáp ứng quản trị nhiều điểm kinh doanh. Không đi sâu vào schema, API, cache hay thuật toán giá vốn tại đây.

## 2. Cơ sở nghiệp vụ

Ba khái niệm phải phân biệt: Capability là chức năng được tổ chức lựa chọn; Permission là quyền thao tác của Member trong phạm vi làm việc hợp lệ; View là thông tin màn hình và thao tác UI được phép hiển thị. Activity chỉ dùng gợi ý. Preset là tập Capability cấu hình sẵn, không phải loại tài khoản cố định.

Ví dụ: Group bật bán hàng và kho; Merchant A chọn cả hai, Merchant B chỉ chọn bán hàng. Staff có quyền xem kho tại Merchant B vẫn không được phát sinh nghiệp vụ kho vì chức năng không bật. Staff tại Merchant A không có quyền nhập kho cũng không được nhập kho dù Capability bật. Tuy nhiên nghiệp vụ bán hàng được phép vẫn phải thực hiện trừ tồn nội bộ khi chính sách bán hàng yêu cầu; không bắt nhân viên có thêm quyền nhập/xuất kho thủ công chỉ để hoàn tất Order. Quyền của nghiệp vụ gốc và quyền quản trị độc lập không đồng nhất.

## 3. Các quyết định đã chốt — Không hỏi lại

- Group là cấu hình mặc định và giới hạn tối đa. Merchant chưa cấu hình riêng kế thừa Group; có cấu hình riêng chỉ được chọn trong tập Group. Store tương tự trong phạm vi Merchant.
- Không bật vượt cấp trên; không dùng Mandatory Policy riêng chỉ để giải quyết kế thừa.
- Group tạo ngay khi đăng ký; Setup Wizard bắt buộc chọn ít nhất một nhu cầu hợp lệ.
- Người dùng chọn chức năng, hệ thống tự thực thi plugin phù hợp; người dùng không tự sắp xếp plugin.
- Cấu hình không thay thế Authorization. View không phải nguồn quyền mới. Backend kiểm tra quyền và phạm vi thực tế.
- Tắt chức năng không xóa lịch sử hoặc bỏ qua nghĩa vụ đã phát sinh. Thiếu dữ liệu hoặc lỗi kỹ thuật không phải lý do fallback sang bán hàng đơn giản.
- UI đơn giản/nâng cao cùng dữ liệu và quyền; Overview thích ứng; chức năng truy cập gần nhất lưu khoảng 20–30 phút.
- Giữ nền tảng User Management hiện hữu, bổ sung delta. Tham chiếu [TL-00 — Quyết định nền tảng đã thống nhất](TL-00%20%E2%80%94%20Quy%E1%BA%BFt%20%C4%91%E1%BB%8Bnh%20n%E1%BB%81n%20t%E1%BA%A3ng%20%C4%91%C3%A3%20th%E1%BB%91ng%20nh%E1%BA%A5t%20433185022afc8158b4d2d29289b260a1.md).

## 4. Câu hỏi thảo luận

### CFG-Q01 — Kế thừa hay cấu hình riêng

Bối cảnh: Group ban đầu bật Sales và Cash. Merchant A kế thừa; Merchant B chọn riêng chỉ Sales. Sau đó Group bổ sung Inventory. Merchant A có thể nhận chức năng mới theo kế thừa; Merchant B không nhất thiết muốn nhận.

Câu hỏi: ông có đồng ý khi chọn cấu hình riêng thì Merchant/Store sở hữu một tập chức năng rõ ràng và không tự nhận chức năng cấp trên mới bật? Có cho phép cấp dưới chủ động chọn tập rỗng khi muốn tạm thời không sử dụng nghiệp vụ nào, hay bắt buộc luôn có ít nhất một chức năng? (Quy tắc bắt buộc chọn tại Setup Wizard đã chốt, không hỏi lại.)

Đề xuất: hai chế độ rõ ràng — kế thừa toàn bộ hoặc lựa chọn riêng; không tạo cơ chế ghi đè từng thuộc tính nếu chưa cần. Cấp dưới có thể trở lại kế thừa qua thao tác xác nhận. Tập rỗng phải được phân biệt với chưa có cấu hình riêng; phương án cho phép hay không cần Owner quyết định.

**Owner trả lời CFG-Q01:** Tôi nghĩ tốt nhất là không có lựa chọn các merchant phải tuân theo cấu hình group

**ChatGPT review CFG-Q01:** Owner muốn Merchant tuân theo cấu hình Group, không có lựa chọn riêng. Đây là thay đổi so với CFG-02/TL-00/TL-01 đã chốt trước đó (cấp dưới được chọn tập con), không phải chỉ diễn giải lại. Đồng ý đơn giản hóa: Group là nguồn cấu hình Capability duy nhất nếu cả Merchant và Store đều kế thừa. Vẫn phân biệt cấu hình nghiệp vụ tại Merchant/Store (catalog, địa điểm, kho, tài khoản thanh toán...) với tập Capability. Cần xác nhận Store có tuân hoàn toàn Group hay còn quyền chọn tập con; xem CFG-R01. Không tự ghi đè tài liệu cũ trước khi chốt.

### CFG-Q02 — Thay đổi cấu hình cấp trên ảnh hưởng cấp dưới

Bối cảnh: Group tắt Inventory trong khi Merchant A và Store A1 đang chọn Inventory. Sau một tháng Group bật lại Inventory. Nếu hệ thống âm thầm phục hồi lựa chọn cũ, Store có thể phát sinh theo dõi tồn mà chưa chuẩn bị; nếu xóa toàn bộ lựa chọn, người quản trị có thể mất cấu hình mong muốn.

Câu hỏi: khi tắt chức năng ở cấp trên, ông muốn cập nhật/xóa lựa chọn tương ứng ở các cấp dưới hay chỉ ngừng hiệu lực và giữ lựa chọn cũ? Nếu bật lại, các cấp có cấu hình riêng phải xác nhận lại hay tự khôi phục? Các cấp kế thừa có nhận thay đổi ngay sau khi điều kiện nghiệp vụ đã hợp lệ không?

Đề xuất: hiển thị ảnh hưởng trước xác nhận, ngừng hiệu lực đồng bộ; cấp dưới cấu hình riêng phải chủ động chọn lại chức năng bị gỡ để tránh tái kích hoạt ngoài ý muốn. Cấp kế thừa theo cấu hình cấp trên, nhưng mọi trường hợp vẫn qua điều kiện sẵn sàng và bảo toàn dữ liệu. Chỉ thay đổi cấu hình, không xóa dữ liệu nghiệp vụ.

**Owner trả lời CFG-Q02:** Tôi đồng ý trước khi bật tắt bất cứ thứ gì trên hệ thống người quản lý phải chịu trách nhiệm sử lý các phần bị ảnh hưởng trước khi thao tác

**ChatGPT review CFG-Q02:** Đồng ý: người có quyền quản trị phải xử lý ảnh hưởng trước khi bật/tắt. Backend cần kiểm tra điều kiện thật sự, không chỉ hiện cảnh báo rồi cho bỏ qua; ví dụ không tắt kho khi còn giao dịch cần xuất kho. Kiểm tra phạm vi toàn bộ Merchant/Store chịu ảnh hưởng nếu cấu hình ở Group, xác nhận lại điều kiện lúc ghi để tránh thay đổi đồng thời. Không xóa dữ liệu nghiệp vụ. Nếu Group là nguồn duy nhất thì không còn vấn đề phục hồi tập lựa chọn riêng của cấp dưới. Các điều kiện cụ thể thuộc từng Module, không xây bộ máy phân tích dependency tổng quát.

### CFG-Q03 — Bật chức năng và điều kiện sẵn sàng

Bối cảnh: cô tạp hóa đang ghi nhận bán hàng, muốn bổ sung kho. Chọn quản lý kho không đồng nghĩa đã biết tồn đầu kỳ. Tương tự, chọn đối soát ngân hàng chưa đồng nghĩa có kết nối ngân hàng hợp lệ.

Câu hỏi: khi chọn một chức năng còn thiếu dữ liệu thiết lập, có cho lưu lựa chọn và hiển thị hướng dẫn hoàn tất cấu hình trước khi thực hiện nghiệp vụ cần chức năng đó, hay yêu cầu hoàn tất thiết lập ngay trước khi bật? Ví dụ có cho tiếp tục bán hàng theo cấu hình cũ trong lúc chuẩn bị kho, sau đó xác nhận thời điểm bắt đầu theo dõi không?

Đề xuất: tách thao tác lựa chọn nhu cầu khỏi thời điểm đưa chức năng vào sử dụng nếu cần chuẩn bị. Chỉ thực thi theo cấu hình hiệu lực đã sẵn sàng; không tự tạo tồn đầu kỳ, không đánh dấu đã kết nối ngân hàng hoặc đã đủ hồ sơ khi chưa đủ điều kiện. Không nhất thiết tạo vòng đời trạng thái chung phức tạp; từng Module xác định điều kiện cần thiết.

**Owner trả lời CFG-Q03:** Chào ông tôi nghĩ khi bật một chức năng sẽ phải thực hiện luồng setup cho chức năng đó ví dụ cô vào thêm chức năng chọn chức năng quản lý kho cô sẽ phải thực hiện thao tác setup như tiến hành xem qua chức năng này sẽ làm gì các biểu mẫu ghi kho xuất kho hệ thống biểu mẫu kiểm hàng các hoạt động cô phải làm trong ngày khi mở chức năng này chức năng tuân theo quy đình gì ban hành ngày nào, cô phải bổ sung các trường dữ liệu gì để mở chức năng này

**ChatGPT review CFG-Q03:** Đồng ý: mỗi chức năng cần thiết lập sẽ có luồng setup riêng khi kích hoạt. Giới thiệu chức năng làm gì, quy trình sử dụng, biểu mẫu nhập/xuất/kiểm kê nếu áp dụng, công việc cần thực hiện, dữ liệu bắt buộc và quy định liên quan (tên văn bản, hiệu lực, phạm vi, nguồn chính thức đã kiểm chứng; không bịa nghĩa vụ). Chức năng đơn giản chỉ cần xác nhận nếu không có dữ liệu bổ sung. Module cung cấp điều kiện và hướng dẫn setup của chính mình. Ví dụ kho phải xác định hàng theo dõi, số lượng đầu kỳ và các dữ liệu cần thiết trước khi áp dụng theo dõi; không tự suy diễn lịch sử. Cần thống nhất cách xử lý khi preset đăng ký ban đầu có chức năng chưa đủ dữ liệu: xem CFG-R02. Không cần Wizard Engine mới.

### CFG-Q04 — Ngừng chức năng đang sử dụng

Bối cảnh: Merchant có đơn hàng chưa hoàn tất, phiếu kho đang xử lý hoặc khoản phải thu chưa thanh toán. Tắt chức năng đột ngột có thể khiến người dùng không thể hoàn tất nghĩa vụ.

Câu hỏi: khi còn nghiệp vụ tồn đọng, ông muốn chặn thao tác tắt và thông báo danh sách lý do, hay cho phép ngừng tạo nghiệp vụ mới nhưng vẫn hoàn tất nghiệp vụ cũ? Sau khi tắt, người có quyền có được xem và xuất dữ liệu lịch sử qua View phù hợp không?

Đề xuất V1: ưu tiên chặn tắt khi có nghĩa vụ chưa giải quyết; hướng dẫn hoàn tất hoặc xử lý hợp lệ rồi thử lại. Không cần engine winding-down chung. Cho xem lịch sử theo Permission và scope, không cho phát sinh nghiệp vụ mới; các thao tác điều chỉnh/hủy/hoàn tiền hợp lệ liên quan lịch sử cần quy tắc riêng ở module tương ứng.

**Owner trả lời CFG-Q04:** Tôi đồng ý đề xuất phải thực hiện các nghĩa vụ chưa giải quyết trước khi ngừng một chức năng nào đó

**ChatGPT review CFG-Q04:** Đồng ý: chặn tắt nếu còn nghĩa vụ chưa giải quyết, trả lý do cụ thể để quản trị viên xử lý trước. Không xây trạng thái winding-down chung cho V1. Nghĩa vụ có thể xuất hiện sau khi tắt (ví dụ hoàn tiền hoặc điều chỉnh chứng từ cũ), cần quy tắc xử lý tại Module tương ứng, không xóa lịch sử và không được dùng việc tắt chức năng để tránh nghĩa vụ. Theo đề xuất đã được đồng ý, giữ quyền xem/xuất lịch sử theo scope và Permission; không phát sinh nghiệp vụ mới không hợp lệ.

### CFG-Q05 — Ai được thay đổi cấu hình?

Bối cảnh: Group Owner quản trị tập chức năng chung; Merchant Manager phụ trách Merchant; Store Manager phụ trách Store. Việc bật kho hay kế toán ảnh hưởng dữ liệu và quy trình chứ không chỉ giao diện.

Câu hỏi: cấp Group chỉ Owner được thay đổi hay có thể ủy quyền cho Role có Permission phù hợp? Merchant Manager/Store Manager có được tự tinh chỉnh trong phạm vi của mình nếu có quyền cấu hình, hay phải yêu cầu cấp trên xác nhận? Có cần ghi lịch sử người thay đổi, trước/sau và thời điểm không?

Đề xuất: tận dụng Role/Permission và phạm vi hiện hữu; không tạo loại tài khoản mới. Không tự cấp Permission khi bật Capability. Cấu hình Group/Merchant/Store kiểm tra quyền đúng scope và giới hạn cấp trên; lưu lịch sử thay đổi có ảnh hưởng nghiệp vụ. Không quyết định mã Permission hoặc cơ chế phê duyệt mới khi chưa khảo sát source.

**Owner trả lời CFG-Q05:**  Tôi đồng ý gợi ý của bạn tận dùng role và permission nhé

**ChatGPT review CFG-Q05:** Đồng ý: tận dụng Role, Permission, WorkingContext và phạm vi đã có; không tạo loại tài khoản mới. Nếu chốt chỉ Group quản lý Capability thì quyền thay đổi tập chức năng phải thuộc phạm vi Group, không mặc nhiên cấp cho Merchant/Store Manager. Các cấp dưới vẫn quản lý dữ liệu và thiết lập vận hành trong phạm vi được giao. Ghi audit người thay đổi, thời điểm, trước/sau và kết quả. Không tự cấp quyền cho Staff khi bật chức năng. Quyền thực thi nghiệp vụ gốc không đòi thêm quyền thao tác thủ công nội bộ nếu nghiệp vụ hợp lệ đã bắt buộc gọi plugin liên quan. Mã permission cụ thể chờ khảo sát source.

### CFG-Q06 — View và Action trong Overview

Bối cảnh: nhân viên có quyền xem sản phẩm nhưng không tạo/sửa, có quyền bán hàng nhưng không được vào màn hình kho. Một chức năng có thể chứa nhiều thao tác có Permission khác nhau. Cô tạp hóa chỉ muốn thấy những gì cần dùng.

Câu hỏi: ông muốn backend trả danh sách View và các Action được phép bên trong mỗi View, hay trả View và tập Permission để frontend tự ánh xạ nút? Với chức năng đã chọn nhưng thiếu thông tin thiết lập, có hiển thị View hướng dẫn thiết lập cho người có quyền quản trị thay vì màn hình nghiệp vụ đang hoạt động không?

Đề xuất: backend xác định View và Action theo Capability, Permission, scope hiện hành; UI ánh xạ sang route/component đã có. Chức năng chưa sẵn sàng có thể hiển thị hướng dẫn phù hợp cho người có quyền. Không xây UI schema động hoặc cấp quyền dựa trên View; API tiếp tục kiểm tra độc lập.

**Owner trả lời CFG-Q06:** Tôi yêu cầu hệ thống backend phải sử lý hết trả về view người dùng có thể và và hành động có thể làm không trả permission để tránh làm lộ permission hệ thống ra UI á.

**ChatGPT review CFG-Q06:** Đồng ý: backend phân giải và trả View cùng Action được phép; UI vận hành không nhận tập Permission nội bộ để tự phân giải. Ví dụ PRODUCT_MANAGEMENT với READ, không có CREATE/UPDATE thì chỉ hiển thị xem. Không dùng Action/View làm bằng chứng authorization khi gửi request. Cần phân biệt giao diện vận hành thông thường với màn hình quản trị Role: người có quyền quản lý phân quyền vẫn cần dữ liệu mô tả quyền có thể cấp theo scope; đề xuất chỉ trả danh mục được phép quản lý qua API chuyên biệt, không trả toàn bộ quyền hệ thống trong session/Overview. Việc che mã Permission không thay thế kiểm tra backend. Xem CFG-R03.

### CFG-Q07 — Thay đổi cấu hình/quyền trong phiên làm việc

Bối cảnh: nhân viên đang mở màn hình bán hàng hoặc kho thì Owner đổi cấu hình hay thu hồi quyền. UI có thể vẫn đang giữ menu và chức năng gần nhất trong 20–30 phút. Nếu backend chỉ tin cấu hình cũ, request có thể vượt phạm vi hiện tại.

Câu hỏi: ông có đồng ý UI tải lại View khi đổi workspace, thay đổi cấu hình hoặc nhận phản hồi không còn quyền, còn backend luôn kiểm tra cấu hình/quyền hiệu lực khi thực hiện request? Khi Order đã tạo nhưng cấu hình thay đổi trước xác nhận thanh toán, có giữ yêu cầu nghiệp vụ đã phát sinh thay vì bỏ qua kho/kế toán không?

Đề xuất: có; không yêu cầu polling liên tục hay WebSocket chỉ vì vấn đề này. Tận dụng cơ chế session/context hiện có, kiểm tra lại khi cần, không coi thời gian nhớ chức năng gần nhất là thời hạn hiệu lực quyền. Giữ đủ bằng chứng cấu hình áp dụng cho giao dịch có nhiều bước; quyền của người thực hiện vẫn kiểm tra theo hiện tại. Cách lưu revision/snapshot và xử lý transaction sẽ chốt cùng module chịu trách nhiệm.

**Owner trả lời CFG-Q07:** Chào oog tôi muốn trên hệ thống của mình mỗi thay đổi gì liên quan đến nhân viên điều phải được thực hiện khi tài khoản nhân viên trong trạng thái inactive như mình đã thảo luận trước đó để đảm bảo ra thao tác đã được tính trước thảo luận và lên lịch trước tránh việc đang thao tác trên hệ thống mà đột nhiên thay đổi trường gây lỗi á 

**ChatGPT review CFG-Q07:** Đồng ý mục tiêu thay đổi có kế hoạch, không đột ngột thay đổi quyền/phạm vi đang sử dụng. Cần phân biệt Member INACTIVE (khóa quyền nghiệp vụ) với đăng xuất, WorkingContext hết hiệu lực hoặc tài khoản IAM bị vô hiệu; không đánh đồng. Đề xuất quy tắc áp dụng cho thay đổi có ảnh hưởng đến quyền, Role, phạm vi làm việc của nhân viên, không áp dụng cho mọi cập nhật thông tin liên hệ. Nếu sửa Role dùng chung, phải tính toàn bộ nhân viên bị ảnh hưởng, không chỉ một người. Thay đổi Capability Group phải xử lý nghiệp vụ bị ảnh hưởng trước, không mặc nhiên buộc toàn bộ Group INACTIVE. Khóa/thu hồi khẩn cấp vì an ninh phải có thể thực hiện ngay theo quyền, không chờ lịch. Backend vẫn kiểm tra trạng thái/quyền hiện hành và yêu cầu nghiệp vụ đã phát sinh; UI tải lại khi đổi workspace hoặc bị từ chối quyền. Cần chốt phạm vi quy tắc INACTIVE ở CFG-R04.

## 5. Kết luận sau phản biện

### Kết luận review

Đã đồng ý: kiểm tra và xử lý ảnh hưởng trước bật/tắt; setup chức năng theo điều kiện thực tế, có hướng dẫn và nguồn quy định nếu áp dụng; chặn ngừng khi còn nghĩa vụ; tận dụng RBAC; backend trả View/Action thay vì Permission trong UI vận hành. Owner đề xuất thay đổi CFG-02 theo hướng Merchant không có tập lựa chọn riêng và yêu cầu thay đổi liên quan nhân viên khi INACTIVE. Hai nội dung này cần xác nhận phạm vi để không mâu thuẫn với đặc tả trước.

### Câu hỏi xác nhận cuối

**CFG-R01 — Chỉ Group sở hữu tập Capability?**

Phương án A (đề xuất): Group là nguồn duy nhất; tất cả Merchant và Store tuân theo cùng tập chức năng. Các cấp dưới vẫn có thiết lập vận hành riêng, không có tập bật/tắt Capability riêng. Ví dụ Group bật kho thì mọi điểm có hàng theo dõi tồn phải tuân theo quy tắc kho; không có nghĩa mọi sản phẩm/dịch vụ đều phải trừ tồn.

Phương án B: Merchant bắt buộc theo Group, nhưng Store được chọn tập con. Giữ thêm cấu hình và kiểm tra ở Store. Ông chọn A hay B?

**Owner trả lời CFG-R01: Tôi muốn hệ thống phải đồng bộ á nê dùng phương án a nhé**

**CFG-R02 — Setup chức năng ngay trong đăng ký hay sau đăng ký?**

TL-01 bắt buộc chọn ít nhất một nhu cầu. Nếu chọn preset bán hàng có kho, kế toán, ngân hàng mà thiếu dữ liệu chuyên biệt, đề xuất hoàn tất setup cơ bản với ít nhất một chức năng hợp lệ và sẵn sàng; phần nâng cao đã chọn nhưng chưa hoàn thành setup chỉ hiện hướng dẫn cho người có quyền, chưa có hiệu lực. Khi bổ sung kho cho cửa hàng đang hoạt động, tiếp tục cấu hình cũ cho đến khi đủ điều kiện và xác nhận kích hoạt; không fallback đối với chức năng đã có hiệu lực. Nếu nghiệp vụ hoặc pháp luật bắt buộc chức năng đó thì không được thực hiện nghiệp vụ thiếu điều kiện. Phương án khác: bắt hoàn tất tất cả setup của preset trước khi đăng ký xong. Ông chọn cách nào?

**Owner trả lời CFG-R02: Tôi đồng í chọn ít nhất một nhu cầu setup cơ bản với ít nhất 1 chức năng hợp lệ và sẵn sàng phần nâng ao đã chon nhưng chưa hoàn thành setup chỉ hiển thị hướng dẫn cho  người có quyền, và tui nghĩ nên chặn thao tác mời nhân viên hay gì thêm nếu chưa setup xong hệ thống. và luồng setup từng chức năng sẽ hiển thị khi người dùng mở chức năng đó lần đầu tiên nhỉ**

**CFG-R03 — Không trả Permission cho UI vận hành và màn hình quản trị Role**

Đề xuất: Overview/session chỉ trả View/Action, không trả danh sách Permission nội bộ. Màn hình quản trị Role được phép lấy danh mục quyền mà actor có quyền quản lý (mô tả dễ hiểu và định danh cần thiết để lưu phân quyền); không cung cấp toàn bộ danh mục ngoài phạm vi. Backend luôn xác minh lại. Ông đồng ý phân biệt hai trường hợp này không?

**Owner trả lời CFG-R03:** Tôi đồng ý thay vì hiển thị permission ta hiển thị tên và phần mô tả permission á người dùng chỉ cần chọn không cần biết mã code và id permission điều đó khiến hệ thống mình bảo mật được code của permission

**CFG-R04 — Phạm vi yêu cầu nhân viên INACTIVE**

Đề xuất: chỉ yêu cầu Member INACTIVE trước thay đổi quản trị có ảnh hưởng trực tiếp đến Role/Permission/phạm vi làm việc của nhân viên; nếu Role dùng chung thay đổi thì phải xét mọi nhân viên chịu tác động. Không yêu cầu INACTIVE chỉ để đổi thông tin liên hệ hoặc khi Group thay đổi Capability (thay vào đó kiểm tra ảnh hưởng nghiệp vụ và thực hiện vào thời điểm phù hợp). Khóa khẩn cấp/thu hồi truy cập theo quyền không được trì hoãn. Backend kiểm tra lại trạng thái hiện hành và không bỏ nghĩa vụ của Order đã phát sinh. Ông đồng ý phạm vi này hay muốn bắt buộc INACTIVE cả khi đổi cấu hình Group?

**Owner trả lời CFG-R04:** Tôi đồng ý

### Kết quả xác nhận lần cuối

**CFG-R01 — APPROVED, thay thế CFG-02 cũ:** Group là nguồn duy nhất sở hữu tập Capability; Merchant và Store không có tập lựa chọn riêng, đều tuân theo cấu hình Group. Cấu hình nghiệp vụ theo địa điểm, catalog, chính sách theo đối tượng và điều kiện sẵn sàng vẫn phân biệt với tập Capability. Những ví dụ và quy tắc kế thừa/chọn tập con ở TL-00, TL-01 và phần đầu TL-02 là lịch sử thảo luận, không dùng làm quy tắc triển khai hiện hành. Khi biên soạn tài liệu chính phải áp dụng quyết định mới.

**CFG-R02 — APPROVED về setup:** Setup cơ bản bắt buộc chọn nhu cầu và có ít nhất một chức năng hợp lệ, sẵn sàng. Chức năng nâng cao được chọn nhưng chưa setup xong chưa có hiệu lực; khi người có quyền mở lần đầu, hiển thị luồng setup chức năng, giải thích quy trình, dữ liệu, biểu mẫu và quy định có căn cứ nếu áp dụng. Có thể mở lại setup nếu chưa hoàn thành. Chỉ kích hoạt sau khi kiểm tra đủ điều kiện; không bỏ qua nghĩa vụ bắt buộc của nghiệp vụ. Owner bổ sung yêu cầu chặn mời nhân viên và các thao tác mở rộng khi hệ thống chưa setup xong; phạm vi cụ thể cần xác nhận bên dưới.

**CFG-R03 — APPROVED:** UI vận hành nhận View/Action đã được backend phân giải, không nhận danh sách mã Permission nội bộ. Giao diện quản trị Role hiển thị tên và mô tả quyền được phép quản lý, không hiển thị code/id Permission. Đề xuất kỹ thuật khi khảo sát: dùng tham chiếu lựa chọn không tiết lộ code/id nội bộ để backend đối chiếu chính xác quyền đã chọn; không dùng tên hiển thị làm khóa quyền, không coi tham chiếu là chứng cứ được cấp quyền, backend kiểm tra scope và quyền quản trị ở mỗi request. Nếu API hiện hữu trả code/id thì chỉ sửa contract cần thiết, không làm lại RBAC. Việc không công khai mã quyền là giảm lộ chi tiết nội bộ, không thay thế authorization.

**CFG-R04 — APPROVED:** Yêu cầu Member INACTIVE trước thay đổi quản trị ảnh hưởng trực tiếp Role/Permission/phạm vi làm việc; với Role dùng chung phải xét toàn bộ nhân viên chịu ảnh hưởng. Không áp dụng cho cập nhật liên hệ thông thường hoặc chỉ vì thay đổi Capability Group. Khóa/thu hồi khẩn cấp theo quyền không bị trì hoãn. Tận dụng trạng thái và quy trình hiện hữu, không tự tạo trạng thái nhân viên mới. Không tự vô hiệu hóa toàn bộ tổ chức. Backend vẫn kiểm tra quyền và nghĩa vụ nghiệp vụ hiện hành.

### CFG-R05 — Phạm vi chặn mở rộng tổ chức khi chưa setup xong

Ví dụ: cô tạp hóa chọn bán hàng và kế toán. Bán hàng đã sẵn sàng, kế toán chưa đủ hồ sơ. Cô có thể bán hàng theo cấu hình hợp lệ. Nhưng cô muốn mời nhân viên bán hàng.

A: Sau khi hoàn tất setup cơ bản và có ít nhất một chức năng sẵn sàng, cho phép mời nhân viên theo chức năng đã sẵn sàng; không cho nhân viên sử dụng phần chưa setup.

B: Chặn mời nhân viên và các thao tác mở rộng tổ chức (ví dụ thêm Merchant/Store) cho đến khi hoàn tất toàn bộ chức năng đã chọn trong setup ban đầu, hoặc bỏ lựa chọn chưa cần một cách hợp lệ. Sau đó việc bổ sung chức năng mới chưa setup không tự khóa nhân viên đã có hay hoạt động hợp lệ đang diễn ra.

Đề xuất B để bám sát yêu cầu mới của Owner, nhưng cần xác nhận đây là giới hạn ở giai đoạn khởi tạo ban đầu, không phải mỗi lần bật thêm chức năng đều khóa việc mở rộng/nhân sự của toàn Group. Không chặn các thao tác cần để hoàn tất setup hoặc xử lý nghĩa vụ. Những chức năng chưa sẵn sàng luôn bị chặn thực thi.

**Owner trả lời CFG-R05:** Ý của Owner là nhân viên muốn sử dụng chức năng nào thì phải đợi chức năng đó setup xong mới được sử dụng. Việc mời nhân viên chỉ là ví dụ, không phải yêu cầu khóa toàn bộ hệ thống.

**ChatGPT review CFG-R05 — APPROVED:** Kiểm soát theo từng chức năng và điều kiện sẵn sàng thực tế tại phạm vi nghiệp vụ. Chức năng đã được Group lựa chọn nhưng chưa hoàn tất setup chỉ cung cấp hướng dẫn/setup cho người có quyền; cả Owner và Staff không được thực thi nghiệp vụ của chức năng đó khi chưa đủ điều kiện. Khi setup hoàn tất, backend phân giải View/Action theo Capability, Permission và scope hiện hành; không tự cấp thêm quyền. Các chức năng đã sẵn sàng tiếp tục hoạt động, bao gồm mời nhân viên hoặc mở rộng tổ chức nếu đáp ứng điều kiện riêng. Không áp dụng phương án B khóa toàn bộ hệ thống; không buộc hoàn tất mọi chức năng tùy chọn mới được mời nhân viên. Không cho phép dùng luồng đơn giản để bỏ qua nghĩa vụ bắt buộc. Quyết định này làm rõ CFG-R02 và thay thế đề xuất chặn mở rộng toàn Group.

Đã hoàn tất phản biện CFG-R01 đến CFG-R05. TL-02 đủ điều kiện trình Owner xác nhận đóng; chưa cập nhật tài liệu chính hoặc source.

## 6. Checklist đóng chủ đề

- [x]  Owner trả lời CFG-Q01 đến CFG-Q07 hoặc xác định nội dung hoãn có lý do.
- [x]  ChatGPT review, phản biện và hỏi bổ sung nếu cần.
- [x]  Chốt quy tắc kế thừa, thay đổi, sẵn sàng, ngừng chức năng, quyền quản trị và View.
- [x]  Owner xác nhận chuyển sang biên soạn sau khi chốt TL-02.
- [x]  Biên soạn cụm tài liệu nền tảng từ TL-00, TL-01, TL-02; xác định đúng trang chính chịu ảnh hưởng và ghi liên kết.
- [ ]  Mở TL-03 — Category, Product và Service sau khi hoàn tất cụm nền tảng.

Không coi chủ đề đã đóng là source đã triển khai. Chưa sửa tài liệu chính, chưa giao Codex.