# TL-01 — Setup Wizard và khởi tạo cấu trúc kinh doanh

## PROMOTED — 12/12/2026

Đã biên soạn vào [00 — Business Architecture & Configuration Foundation](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/00%20%E2%80%94%20Business%20Architecture%20&%20Configuration%20Foundat%20433185022afc8177b829cebdc829d231.md), UC-BCF-01. Áp dụng CFG-R01/R02/R05 mới: Group sở hữu duy nhất Capability; ít nhất một chức năng hợp lệ, sẵn sàng; các chức năng nâng cao setup sau, không khóa toàn Group. Giữ nguyên thảo luận cũ. Chưa triển khai.

<aside>
💬

**CLOSED — Owner xác nhận đóng TL-01.** Đã chốt 7 câu hỏi và 3 câu xác nhận bổ sung. Đã PROMOTED vào tài liệu chính; chưa triển khai hoặc kiểm chứng source.

</aside>

## 1. Mục tiêu và phạm vi

Đăng ký đủ đơn giản để cô tạp hóa sử dụng ngay, nhưng tạo đầy đủ cấu trúc cần thiết để chú Hùng hoặc doanh nghiệp lớn mở rộng. Không yêu cầu người dùng biết các thuật ngữ Group, Merchant, Store. Phạm vi gồm thông tin đầu vào, gợi ý tổ chức, xác nhận khởi tạo và lựa chọn workspace đầu tiên. Chưa thiết kế schema/API chi tiết, chưa sửa source.

## 2. Cơ sở nghiệp vụ

Onboarding có hai phần: người dùng cung cấp nhu cầu tối thiểu; backend tạo cấu trúc tổ chức hợp lệ. Một điểm bán thực tế có thể chứa nhiều hoạt động; không nhất thiết tách Merchant cho từng Activity. Tách khi cần quản lý catalog, kho hoặc hoạt động độc lập. Tên hiển thị giống nhau hoặc chung địa chỉ không làm mất tính độc lập của các bản ghi. Xác thực danh tính không đồng nghĩa đã tạo xong tổ chức.

## 3. Quyết định đã có

- Group được tạo từ đầu; Group lưu chức năng lựa chọn, Merchant/Store kế thừa hoặc chọn tập con.
- Tận dụng Activity hiện có; hỗ trợ gộp hoặc tách kinh doanh và dịch vụ.
- Không bắt buộc CCCD khi đăng ký cơ bản.
- Tự chọn Merchant/Store duy nhất hợp lệ; nhiều lựa chọn thì để người dùng chọn.
- UI đơn giản và nâng cao cùng dữ liệu/quyền; giữ nền tảng quản lý người dùng, chỉ sửa delta cần thiết.

## 4. Câu hỏi thảo luận

### ONB-01 — Dữ liệu tối thiểu của người dùng

Bối cảnh: tài khoản đã đăng nhập qua IAM, nhưng hồ sơ Member có thể chưa đầy đủ. Nếu bắt nhập nhiều thông tin, cô tạp hóa dễ bỏ bước đăng ký; nếu thiếu danh tính hoặc thông tin thực sự cần thiết, việc quản trị và liên hệ gặp khó khăn.

Câu hỏi: ngoài họ tên, ông muốn bắt buộc số điện thoại, email đã xác thực hay trường nào khác? Những thông tin nào chỉ bổ sung khi sử dụng chức năng cần chúng? Có cho phép lấy sẵn thông tin IAM để người dùng xác nhận không?

Đề xuất: tái sử dụng danh tính đã xác thực, chỉ hỏi thông tin nghiệp vụ còn thiếu, không bắt CCCD hoặc hồ sơ thuế ở bước cơ bản. Kiểm tra ràng buộc hiện hữu trước khi chốt trường cụ thể.

**Owner trả lời ONB-01:** chào đối với thông tin các nhân tôi thấy tương đối đủ hiện tại chỉ cần email để thông báo tên để gọi và chắc sẽ thêm số điện thoại để nhân viện tiện thời liên hệ gọi điện, Còn các trường cần thiết sẽ cần khi đến chức năng ví dụ chức năng lập hồ sơ thuế cần căn cước sẽ yêu cầu người dùng nhập căn cước để mở chức năng đó hay khi người dùng thanh toán online đối chiếu trực tiếp trên hệ thống thì yêu càu nhập số ngân hàng chẳng hạn vậy,

**ChatGPT review ONB-01:** Đồng ý: email phục vụ thông báo, tên để xưng hô, điện thoại phục vụ liên hệ. Thu thập bổ sung theo chức năng: CCCD khi thực sự cần cho hồ sơ thuế, thông tin tài khoản khi kết nối đối soát ngân hàng. Không mặc định CCCD hay số tài khoản đủ để xác minh nghiệp vụ; yêu cầu cụ thể phải được kiểm chứng tại module tương ứng. Tận dụng IAM, tránh nhập trùng. Còn cần xác nhận điện thoại bắt buộc hay tùy chọn khi setup.

### ONB-02 — Tên và địa chỉ kinh doanh

Bối cảnh: người dùng khai tên cửa hàng và địa chỉ một lần, hệ thống có thể gợi ý tên Group/Merchant/Store. Nhưng một người bán online hoặc làm dịch vụ lưu động có thể không có cửa hàng vật lý cố định.

Câu hỏi: địa chỉ bắt buộc ngay khi setup hay có thể bổ sung sau cho mô hình không có địa điểm cố định? Khi chỉ có một hoạt động, có dùng chung tên đã nhập cho cả ba cấp không? Người dùng có được đổi tên đề xuất trước xác nhận?

Đề xuất: tên cửa hàng bắt buộc; gợi ý tên có thể chỉnh; không bịa địa chỉ. Trường địa chỉ và cách xử lý điểm kinh doanh online cần Owner chốt.

**Owner trả lời ONB-02:** Chào về địa chỉ không cần bắt buộc và tên thì hệ thống nên chủ động gợi ý cho người dùng luôn ví dụ khi điền xong group và các cấu hình thì gợi ý đặt tên merchant kèm hoạt đọng như tôi đã từng nói á 

**ChatGPT review ONB-02:** Đồng ý: địa chỉ không bắt buộc, không điền địa chỉ giả. Tên Merchant được gợi ý từ tên Group và Activity; tên Store gợi ý theo cơ sở/địa điểm nếu có. Đề xuất cho Owner chỉnh tên trước xác nhận. Store vẫn tồn tại như điểm vận hành logic dù không có địa chỉ vật lý.

### ONB-03 — Gợi ý gộp/tách từ Activity

Bối cảnh: chú Hùng bán xe, phụ tùng và sửa xe. Gộp giúp một Order có cả hàng hóa và công sửa, dùng chung catalog/kho của Merchant. Tách phù hợp khi muốn vận hành độc lập; không tự chia sẻ dữ liệu xuyên Merchant.

Câu hỏi: mặc định đề xuất gộp tất cả Activity vào một Merchant, hay đề xuất tách nhóm hàng hóa/dịch vụ và cho phép gộp? Khi nhiều Activity cùng loại, có gộp chúng mặc định không? Nếu chưa phân loại được Activity thì hỏi người dùng hay cho phép cấu hình thủ công?

Đề xuất: ưu tiên một Merchant cho một cơ sở vận hành chung; chỉ tách theo lựa chọn xác nhận. Mapping Activity phải dựa trên dữ liệu thực tế sau khảo sát Antigravity, không tạo taxonomy trùng.

**Owner trả lời ONB-03:** Tôi đồng ý với ý kiến của bạn là gộp sẽ gọn hơn và chỉnh chu hơn vì tôi quen dòm cách kinh doanh cellphones là nơi bán hàng riêng và nơi chỉnh sửa và bảo trì riêng nên tôi nói vậy đối với mô hình chú Hùng thì tất cả cùng chung một merchant luôn thì tiện vì chú có thể bán một xe khách hàng yêu cầu thay nhớ sau mua xe, thay gương hay nâng cấp pô trong cùng một lượt mua và nếu tách riêng chú hùng phải tạo nhiều đơn hàng nhưng gộp chung thì chú chỉ cần một hóa đơn cho tất cả.

**ChatGPT review ONB-03:** Đồng ý: mặc định gộp các hoạt động cùng cơ sở vào một Merchant, cho phép tách khi Owner có nhu cầu quản trị riêng. Ví dụ bán xe, nhớt, gương và công thay cùng giao dịch. Một Order/phiếu tính tiền chung là mục tiêu; việc phát hành hóa đơn điện tử chung cần đáp ứng quy định áp dụng, chưa chốt tại onboarding. Không tự chia sẻ catalog hoặc kho xuyên Merchant.

### ONB-04 — Chọn chức năng và xác nhận đề xuất

Bối cảnh: cô tạp hóa có thể chọn chỉ thu chi hoặc bán hàng đơn giản. Chú Hùng chọn hàng hóa và dịch vụ. Một doanh nghiệp có thể cần kho, chứng từ, kế toán. Group lưu tập chức năng đã chọn; không bắt người dùng tự cấu hình từng plugin.

Câu hỏi: người dùng có được bỏ qua toàn bộ lựa chọn và dùng chức năng nền tảng trước không? Có muốn đề xuất sẵn chức năng theo Activity nhưng phải xác nhận? Với Merchant/Store mới, mặc định kế thừa cấu hình Group/Merchant hay muốn cho phép tinh chỉnh ngay trên bước xác nhận nâng cao?

Đề xuất: chọn nhu cầu bằng ngôn ngữ dễ hiểu; mặc định kế thừa; chỉ hiển thị tinh chỉnh nếu người dùng mở phần nâng cao. Không tự kích hoạt ngoài lựa chọn xác nhận.

**Owner trả lời ONB-04: Đúng vậy mình sẽ cấu hình sẵn các tập chức năng như chỉ bán hàng, hay bán hàng theo dõi kho, hay bán hàng tuân thủ thuế….**

**ChatGPT review ONB-04:** Đồng ý: cung cấp các preset như bán hàng, bán hàng có kho, bán hàng quản trị thuế; preset là tập chức năng gợi ý, không phải loại tài khoản hay engine mới. Group lưu tập chức năng được xác nhận; cấp dưới kế thừa hoặc chọn tập con. Tên preset và điều kiện thuế cần đặc tả sau. Đề xuất cho phép chọn chỉ thu chi; cần xác nhận có cho bỏ qua toàn bộ chức năng tùy chọn hay không.

### ONB-05 — Hoàn tất setup và xử lý lỗi

Bối cảnh: một lần xác nhận tạo Member/hồ sơ, Group, Merchant, Store, binding, Role Owner, WorkingContext và cấu hình phù hợp. Gửi lại request hoặc lỗi giữa chừng không được tạo trùng tổ chức hay cấp quyền thiếu nhất quán.

Câu hỏi: ông muốn lưu bản nháp setup để tiếp tục khi thoát, hay chỉ lưu khi hoàn tất? Nếu khởi tạo thất bại, có cho quay lại sửa và thử lại trên cùng hồ sơ không? Có cần thông báo rõ phần chưa hoàn tất thay vì đưa người dùng vào workspace lỗi?

Đề xuất: luồng xác nhận idempotent, thao tác nội bộ cần nhất quán trong cùng transaction; không đánh dấu setup thành công nếu chưa đủ cấu trúc. Lưu nháp là lựa chọn UX cần chốt, không bắt buộc tạo Entity mới.

**Owner trả lời ONB-05:** đúng vậy tôi đề xuât luồng setup sẽ cùng 1 transaction nếu lỗi 1 thì hoàn tất hết rồi báo lỗi về phần UI tôi đã setup sẵn những gì người dùng nhập sẽ lưu tạm vào cookie để tiện khi lỗi họ khong phải nhập đi nhập lại sẽ khiến họ từ bỏ hệ thống ngay từ bước setup wizard

**ChatGPT review ONB-05:** Đồng ý mục tiêu giữ dữ liệu nhập và tránh tạo dở dang. Cụm 'nếu lỗi 1 thì hoàn tất hết' cần xác nhận ý là rollback toàn bộ thay đổi DB trong transaction nếu một bước thất bại, không phải commit các bước còn lại. Retry không tạo trùng; IAM bên ngoài transaction DB cần xử lý riêng nếu có thao tác bên ngoài. Cookie draft UI hiện hữu theo Owner báo cáo, chưa kiểm tra source; chỉ giữ dữ liệu tối thiểu, không chứa mật khẩu/token/CCCD/thông tin ngân hàng, giới hạn thời gian, xóa khi hoàn tất/đăng xuất và tránh dùng chung giữa tài khoản. Không tin dữ liệu cookie khi backend xác nhận. Nếu cookie hiện có không phù hợp thì sửa nhẹ cơ chế draft, không tạo engine mới.

### ONB-06 — Workspace đầu tiên và đường vào quản trị nâng cao

Bối cảnh: người dùng chỉ có một Merchant/Store hợp lệ nên vào thẳng. Có nhiều Merchant/Store thì cần chọn. Group Owner có thể quản trị cấp Group mà không cần Store.

Câu hỏi: sau setup với một điểm kinh doanh, vào trang chủ thích ứng theo chức năng hay vào ngay chức năng chính (ví dụ thu chi)? Khi nhiều điểm kinh doanh, có nhớ lựa chọn gần nhất để gợi ý lần đăng nhập sau hay luôn yêu cầu chọn? Nút cấu hình nâng cao đặt ở đâu trong trải nghiệm đơn giản?

Đề xuất: trang chủ theo capability, có thao tác nhanh; chỉ tự chọn duy nhất hợp lệ, mọi lựa chọn gần nhất phải xác minh lại quyền/phạm vi. Quản trị nâng cao luôn truy cập theo quyền.

**Owner trả lời ONB-06:** chào ông tôi nghĩ đơn giản nhất là vào trang overview chọn chức năng vầ chỉ lưu chức năng gần nhất trong 20 30p thui ông, Và UI phát triển thông minh kiểm xoát permission mỗi UI và backend kiểm soát permisison mỗi Controller nên không sợ

**ChatGPT review ONB-06:** Đồng ý: vào Overview theo capability và permission; chỉ lưu chức năng gần nhất khoảng 20–30 phút để tiện truy cập. Đề xuất dùng 30 phút làm mặc định nếu Owner đồng ý; không coi đây là TTL xác thực. Kiểm tra lại quyền và workspace khi dùng lựa chọn đã lưu, xóa khi đăng xuất/chuyển ngữ cảnh không hợp lệ. UI kiểm soát hiển thị; backend kiểm tra controller và invariant tài nguyên khi thực thi. Không cần bắt người dùng chọn lại duy nhất một Store hợp lệ.

### ONB-07 — Tương thích người dùng hiện hữu

Bối cảnh: thiết kế cũ có Merchant độc lập và Group Upgrade khi thêm Merchant thứ hai. Quy tắc mới tạo Group ngay từ đầu cho đăng ký mới. Không biết thực tế database có bao nhiêu Merchant độc lập và dữ liệu liên quan.

Câu hỏi: ông muốn ưu tiên luồng đăng ký mới trước và giữ tương thích legacy đến khi khảo sát xong, hay yêu cầu tất cả người dùng hiện hữu chuyển sang Group trước khi sử dụng chức năng mới? Không quyết định migration dữ liệu khi chưa có bằng chứng source và database.

Đề xuất: khảo sát và lập phương án riêng; giữ ID, quyền, lịch sử, binding hợp lệ; không tự chạy migration hay sửa dữ liệu thật.

**Owner trả lời ONB-07:** Chào ông hệ thống đang phát triển thì làm gì có người dùng nào hiện hữu ?

**ChatGPT review ONB-07:** Đồng ý: Owner xác nhận chưa có người dùng thực tế, không cần thiết kế migration khách hàng production chỉ để giữ mô hình Merchant độc lập. Tuy nhiên dữ liệu dev/test và migration đã có vẫn cần khảo sát; sửa caller và ràng buộc liên quan Group Upgrade, không tự reset database hay sửa migration đã áp dụng. Giữ phần User Management hợp lệ; chỉ delta. Không khẳng định database trống.

## 5. Kết luận sau phản biện

### Kết luận review

Đã thống nhất định hướng: hồ sơ tối thiểu và bổ sung theo nhu cầu; địa chỉ tùy chọn; mặc định gộp Merchant, cho phép tách; preset chức năng; khởi tạo nhất quán và giữ bản nháp UI; vào Overview, nhớ chức năng gần nhất 20–30 phút; không yêu cầu migration khách hàng production vì chưa có người dùng thật.

### Câu hỏi xác nhận cuối (không mở chủ đề mới)

**ONB-R01:** Số điện thoại có bắt buộc tại setup không? Đề xuất tùy chọn, bổ sung sau khi cần liên hệ.

**Owner trả lời ONB-R01:** đồng ý đề xuất tùy chọn bổ sung sau khi cần liên hệ

**ONB-R02:** Xác nhận lỗi một bước thì rollback toàn bộ transaction DB, giữ bản nháp UI để thử lại? Đề xuất đồng ý với nguyên tắc này.

**Owner trả lời ONB-R02:** Tôi đồng ý

**ONB-R03:** Cho phép không chọn chức năng tùy chọn nào và vào Overview để chọn sau? Đề xuất có; preset chỉ gợi ý.

**Owner trả lời ONB-R03:** Chốt phương án A: bắt buộc phải chọn trong luồng Setup Wizard.

**Kết luận APPROVED:** Người dùng phải xác nhận ít nhất một tập chức năng (preset) hoặc chức năng nghiệp vụ hợp lệ trước khi hoàn tất Setup Wizard. Không cho hoàn tất với tập chức năng tùy chọn rỗng. Preset chỉ là tập chức năng gợi ý, không phải loại tài khoản cố định. Backend xác minh lựa chọn và lưu tập chức năng đã xác nhận tại Group; Merchant/Store kế thừa hoặc chọn tập con hợp lệ. Sau khi khởi tạo thành công, Overview hiển thị chức năng hiệu lực theo cấu hình và Permission. Có thể bổ sung chức năng sau. Nếu chưa chọn chức năng, UI hướng dẫn chọn và backend từ chối hoàn tất setup.

**Tổng hợp xác nhận cuối:** ONB-R01 — điện thoại tùy chọn; ONB-R02 — rollback toàn bộ transaction DB khi một bước thất bại, giữ bản nháp UI; ONB-R03 — bắt buộc lựa chọn chức năng trước khi hoàn tất. Cả ba đã được Owner xác nhận. Các chi tiết tên preset, TTL chính xác trong khoảng 20–30 phút, mapping Activity, trường thuế/ngân hàng và contract kỹ thuật sẽ được chốt khi phân tích tương ứng hoặc khảo sát source; không cần tạo thêm kiến trúc lúc này. Owner đã xác nhận đóng TL-01. Nội dung đã chốt được giữ nguyên để biên soạn đặc tả chính sau khi hoàn thành cụm nền tảng; chưa cập nhật tài liệu chính.

## 6. Checklist đóng chủ đề

- [x]  Owner trả lời các câu ONB-01 đến ONB-07 hoặc xác định câu nào hoãn có lý do.
- [x]  ChatGPT đối chiếu các câu trả lời, phản biện mâu thuẫn và bổ sung câu hỏi nếu cần.
- [x]  Chốt luồng setup, dữ liệu tối thiểu, gợi ý tổ chức, workspace và phạm vi legacy.
- [x]  Owner xác nhận đóng TL-01.
- [x]  Mở [TL-02 — Business Configuration & View Resolution](TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md) theo kết quả TL-01.

## Cập nhật triển khai GRADUATION-10 — 14/12/2026

Các quyết định đã chốt trong `TL-01` (`ONB-01`..`ONB-07`, `ONB-R01`..`ONB-R03`) và [MEM-06](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng/01%20%E2%80%94%20Membership%20Member%20&%20WorkingContext/MEM-06%20%E2%80%94%20Setup%20Wizard%20%E2%80%94%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20doanh%20nghi%E1%BB%87p%20432185022afc81b387fdd503b048f8de.md) đã được triển khai và kiểm chứng thực tế trên Local QA và AWS EC2 (`be-20261214-rc5`, `fe-20261214-cloud-v3`, seed `business-owner-permissions-and-role.sql`):

- **Đơn giản hóa Setup Wizard (3 bước):** Không bắt buộc nhập lại thông tin Cửa hàng; số điện thoại tùy chọn; mục **Tùy chỉnh cửa hàng đầu tiên** ẩn mặc định ở Bước 3 và cho phép mở rộng khi Owner muốn đặt tên/mã/địa chỉ Store khác với đơn vị kinh doanh.
- **Tự động khởi tạo Store kế thừa:** Khi `store` / `storeBusinessActivities` bỏ trống, Backend tạo cửa hàng đầu tiên `ACTIVE` trong cùng transaction với Group/Merchant/WorkingContext và sinh mã `ST-[A-Z2-9]{8}`.
- **Không auto-select FINANCE & không tạo dữ liệu giả:** `FINANCE` yêu cầu `MoneyAccount ACTIVE` thực tế mới đạt sẵn sàng (`409` nếu cố chọn sớm ở Setup Wizard); `SALES` và `INVENTORY` sẵn sàng ngay khi có Store `ACTIVE`.
- **Idempotency & Chống ghi đè:** `POST /api/v1/merchants/setup-wizard/group` trả `201` khi replay cùng `Idempotency-Key` và cùng payload, `409 GROUP_SETUP_IDEMPOTENCY_CONFLICT` khi thay đổi payload trên cùng khóa.
- **Điều hướng Workspace theo WorkingContext & quyền Backend:** Hoàn tất Setup cho phép vào thẳng bảng điều khiển đơn vị kinh doanh hoặc Không gian Group (`/workspace-start`); Landing Page nhận diện phiên đăng nhập im lặng để hiển thị CTA vào không gian làm việc/đăng xuất thay cho vòng lặp đăng nhập.
- [x]  Khi đủ cụm thiết kế, chuyển đặc tả chính và ghi liên kết.