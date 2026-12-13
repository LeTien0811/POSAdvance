# 00 — Business Architecture & Configuration Foundation

<aside>
📚

**ARCHIVE / TRACEABILITY — BẢN TỔNG HỢP LỊCH SỬ TL-00, TL-01, TL-02**

Owner yêu cầu giữ nguyên trang 00 để truy vết. Nội dung bên dưới là bản tổng hợp tại thời điểm biên soạn 12/12/2026; không phải đặc tả song song bắt buộc đọc. Các quy tắc nghiệp vụ hiện hành được tích hợp trực tiếp vào trang tổng quan, Modular và Use Case gốc. Khi có mâu thuẫn, dùng nội dung hiện hành tại đúng Modular/Use Case; không dùng bản lưu này để ghi đè tài liệu gốc. Không xóa hoặc đổi ID trang. Tham chiếu: [Xây Dựng quản lý hệ thống của Người Dùng](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md) · [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md).

</aside>

<aside>
📘

**ĐẶC TẢ NGHIỆP VỤ NỀN TẢNG — POSADVANCE**

Business baseline 1.0 — 12/12/2026 (UTC+7). Biên soạn từ quyết định Owner tại TL-00, TL-01, TL-02. APPROVED đối với các quyết định đã chốt; bản biên soạn chờ Owner rà soát. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Không phải lệnh triển khai hoặc xác nhận tuân thủ pháp luật.

</aside>

## 1. Mục đích và phạm vi

PosAdvance là nền tảng quản trị kinh doanh linh hoạt, từ sổ thu chi điện tử đến ERP đầy đủ. Một cô bán tạp hóa có thể chỉ ghi nhận tiền thu/chi hoặc đơn bán hàng. Chú Hùng có thể bán xe, phụ tùng và dịch vụ sửa chữa trong cùng giao dịch. Doanh nghiệp lớn có thể kết hợp tồn kho, công nợ, kế toán, chứng từ, phê duyệt và AI. Người dùng mở rộng trên cùng dữ liệu và nền tảng, không phải chuyển hệ thống vì nhu cầu thay đổi.

Đặc tả này thống nhất cấu trúc tổ chức, onboarding, Capability, setup chức năng, authorization, View/Action và tổ hợp chức năng nghiệp vụ. Không xác lập schema vật lý, endpoint, danh sách Permission/Capability cuối cùng, cơ chế thuế hay thuật toán kho. Những nội dung đó thuộc đặc tả Module hoặc kế hoạch kỹ thuật sau khảo sát.

Nguyên tắc: đơn giản hóa kiến trúc nhưng đặc tả đầy đủ; không phân loại tài khoản cứng theo quy mô; không bắt người dùng tự lắp plugin. Không tạo dependency giả. Không thay đổi nghiệp vụ đã chốt khác nếu không được nêu rõ tại mục supersession.

## 2. Thuật ngữ và quyền sở hữu

| Thuật ngữ | Trách nhiệm / ý nghĩa |
| --- | --- |
| Group — Cấu hình hệ thống | Root tổ chức; nguồn duy nhất sở hữu tập Capability lựa chọn và cấu hình hiệu lực; hoạt động kinh doanh chung |
| Merchant — Cấu hình kinh doanh | Đơn vị kinh doanh; phạm vi catalog, Category/Product/Service, Activity và chính sách kinh doanh |
| Store — Điểm kinh doanh | Địa điểm hoặc điểm vận hành logic; phạm vi giao dịch Order, tồn kho, hoạt động nhập/xuất và dữ liệu vận hành tương ứng |
| Activity | Hoạt động kinh doanh dùng gợi ý chức năng và cấu trúc; không tự cấp quyền |
| Capability | Chức năng nghiệp vụ được Group lựa chọn; khác với điều kiện sẵn sàng và Permission |
| Preset | Tập Capability gợi ý do hệ thống định nghĩa sẵn; không phải loại tài khoản cố định |
| Function Setup | Thiết lập, hướng dẫn và kiểm tra điều kiện cần để chức năng có hiệu lực |
| Member / WorkingContext | Danh tính nghiệp vụ, kỳ làm việc và phạm vi được phép theo nền tảng hiện hữu |
| Role / Permission | Quyền nghiệp vụ do Authorization kiểm soát |
| View / Action | Kết quả backend phân giải màn hình và thao tác UI được phép; không phải quyền độc lập |
| Business Plugin | Chức năng nghiệp vụ có contract rõ ràng, tái sử dụng từ Module |
| Composite Plugin / Flow | Luồng do hệ thống định nghĩa để điều phối plugin nhỏ theo bối cảnh |

Module sở hữu dữ liệu domain và kiểm tra invariant của mình. Group/Merchant/Store là phạm vi tổ chức, không phải Entity chứa mọi giao dịch. Không mặc định một Group/Merchant là một chủ thể thuế/kế toán; phân tích pháp lý riêng. Catalog và dữ liệu kinh doanh không tự chia sẻ xuyên Merchant, giao dịch không tự chia sẻ xuyên Store.

## 3. Business Rules nền tảng

| ID | Quy tắc hiện hành |
| --- | --- |
| BCF-01 | Đăng ký tổ chức mới luôn tạo Group, Merchant và Store hợp lệ; Group Owner ban đầu |
| BCF-02 | Group là nguồn duy nhất của tập Capability. Merchant/Store không có tập bật/tắt riêng |
| BCF-03 | Merchant/Store có dữ liệu, chính sách và thiết lập nghiệp vụ riêng theo scope, không ghi đè Capability |
| BCF-04 | Activity chỉ gợi ý; người có quyền xác nhận nhu cầu |
| BCF-05 | Setup cơ bản phải chọn nhu cầu và có ít nhất một chức năng hợp lệ, sẵn sàng |
| BCF-06 | Chức năng chưa setup xong không được thực thi; chỉ cung cấp hướng dẫn/setup cho người có quyền |
| BCF-07 | Sẵn sàng theo chức năng và phạm vi nghiệp vụ, không khóa chức năng không liên quan |
| BCF-08 | Bật/tắt phải xử lý ảnh hưởng và kiểm tra điều kiện backend; chặn tắt khi còn nghĩa vụ |
| BCF-09 | Không xóa lịch sử, không bỏ nghĩa vụ, không hồi tố dữ liệu giả khi thay cấu hình |
| BCF-10 | Capability không tự cấp Permission; Permission không thay thế Capability hoặc scope |
| BCF-11 | Backend phân giải View/Action; UI vận hành không nhận danh sách Permission nội bộ |
| BCF-12 | Thay đổi quyền/phạm vi nhân viên theo kế hoạch phải xét trạng thái Member INACTIVE và người chịu ảnh hưởng; khóa khẩn cấp không trì hoãn |
| BCF-13 | Hệ thống tự chọn luồng/plugin; người dùng không tự sắp xếp |
| BCF-14 | Không fallback để bỏ qua bước bắt buộc khi thiếu dữ liệu hoặc lỗi |
| BCF-15 | Tận dụng User Management hiện hữu; chỉ sửa phần chênh lệch cần thiết |

## 4. Cấu trúc tổ chức và cấu hình

Group → Merchant → Store là mô hình chung ngay từ lần setup đầu tiên. Cấu hình Capability được đọc từ Group đã xác minh thông qua quan hệ tổ chức và WorkingContext, không nhận Group tùy ý từ client. Ví dụ Group bật bán hàng, thu chi, kho: mọi Merchant/Store trực thuộc tuân theo tập này; không lưu thêm tập lựa chọn độc lập tại từng cấp. Tuy nhiên từng Store có số lượng tồn, dữ liệu thiết lập và điều kiện thực hiện khác nhau; từng Merchant có catalog riêng. Dịch vụ không tự trở thành hàng tồn chỉ vì Group bật kho.

Khi có hàng hóa và dịch vụ tại cùng cơ sở, mặc định đề xuất gộp một Merchant. Owner có thể chọn tách nếu muốn vận hành độc lập. Ví dụ bán xe kèm nhớt, gương và công lắp trong một lần mua có thể tạo một Order với các dòng hàng/dịch vụ. Không mặc định tách hóa đơn theo Activity. Điều kiện hóa đơn điện tử chính thức thuộc đặc tả pháp lý tương ứng. Không tự gộp/tách lại tổ chức đã có giao dịch hoặc chuyển quyền sở hữu lịch sử.

Tên UI đơn giản: Cấu hình hệ thống, Cấu hình kinh doanh, Điểm kinh doanh. UI nâng cao có thể dùng Group/Merchant/Store. Hai cách trình bày dùng chung dữ liệu và quyền.

## 5. UC-BCF-01 — Setup Wizard khởi tạo tổ chức

**Tác nhân:** người dùng đã xác thực, đủ điều kiện tự khởi tạo tổ chức theo quy tắc Member hiện hữu. Không áp dụng để ghi đè luồng tiếp nhận lời mời nhân viên.

**Tiền điều kiện:** danh tính hợp lệ; kiểm tra trạng thái Member/WorkingContext và điều kiện onboarding theo đặc tả Membership; không tạo thêm kỳ làm việc trái invariant.

### Dữ liệu đầu vào

| Nhóm | Yêu cầu |
| --- | --- |
| Cá nhân | Tên và email xác thực; số điện thoại tùy chọn; tận dụng dữ liệu IAM hợp lệ |
| Tổ chức | Tên kinh doanh/Group; Activity hiện hữu và nhu cầu sử dụng |
| Merchant/Store | Hệ thống gợi ý tên Merchant theo Group và Activity, gợi ý điểm kinh doanh; địa chỉ tùy chọn, không điền giả |
| Capability | Chọn ít nhất một nhu cầu/preset hợp lệ, xác nhận tập chức năng; ít nhất một chức năng sẵn sàng |
| Bổ sung theo nhu cầu | CCCD, dữ liệu thuế, tài khoản ngân hàng chỉ thu khi chức năng thật sự cần; không yêu cầu đồng loạt khi đăng ký |

### Luồng chính

1. Xác thực qua IAM và phân giải danh tính; xác định người dùng cần setup.
2. Thu nhận/xác nhận thông tin tối thiểu; kiểm tra dữ liệu hợp lệ và không bắt nhập lại thông tin đã có không cần thiết.
3. Chọn Activity và tên kinh doanh. Hệ thống gợi ý cấu trúc Group/Merchant/Store; mặc định gộp hoạt động cùng cơ sở, cho phép chọn tách. Người dùng xác nhận đề xuất.
4. Hiển thị preset theo nhu cầu, ví dụ thu chi, bán hàng đơn giản, bán hàng có kho, quản trị nâng cao. Đây là ví dụ, không phải danh sách mã chính thức.
5. Người dùng xác nhận ít nhất một chức năng hợp lệ, hoàn thành điều kiện của ít nhất một chức năng sẵn sàng. Các chức năng nâng cao đã chọn nhưng chưa đủ dữ liệu được giữ ở mức nhu cầu chưa hiệu lực.
6. Backend xác minh toàn bộ dữ liệu và quyền khởi tạo. Tạo hoặc hoàn thiện Member, Group, Merchant, Store, binding, Role Owner, WorkingContext, lịch sử và cấu hình liên quan theo contract hiện hữu được điều chỉnh. Không tạo trùng khi gửi lại.
7. Các thay đổi DB nội bộ cần nhất quán được thực hiện trong một transaction; chỉ công bố setup hoàn tất sau commit thành công.
8. Sau thành công, điều hướng Overview phù hợp với cấu hình và quyền. Nếu chỉ có một Merchant/Store hợp lệ thì tự chọn; nhiều lựa chọn thì cho chọn trong phạm vi hợp lệ; tác vụ quản trị Group không bị buộc chọn Store nếu không cần.

### Luồng thay thế và ngoại lệ

- Chỉ thu chi: không bắt tạo Product/Order, tồn đầu kỳ hoặc sổ kế toán giả.
- Chọn bán hàng và kho nhưng kho chưa đủ dữ liệu: có thể hoàn tất setup cơ bản nếu bán hàng độc lập hợp lệ và sẵn sàng. Kho chưa hiệu lực; chỉ người có quyền thấy hướng dẫn thiết lập. Không cho bán theo luồng thiếu nghĩa vụ pháp lý/nghiệp vụ bắt buộc.
- Không chọn chức năng hoặc không có chức năng sẵn sàng: không hoàn tất setup; trả lý do và hướng dẫn bổ sung.
- Không có địa chỉ: vẫn tạo điểm kinh doanh logic, yêu cầu địa chỉ sau nếu một nghiệp vụ cụ thể cần.
- Request lặp hoặc lỗi giữa transaction: rollback toàn bộ thay đổi DB thuộc lần setup thất bại; không có tổ chức nửa chừng, không cấp quyền dở dang. Giữ bản nháp UI và cho thử lại; không tạo bản ghi trùng khi response bị mất sau commit.
- Cookie draft đã được Owner báo cáo có sẵn; cần khảo sát cách lưu, giới hạn dữ liệu và thời gian. Không lưu mật khẩu/token/CCCD/dữ liệu ngân hàng trong draft; phân biệt người dùng, xóa khi hoàn tất/đăng xuất; backend không tin dữ liệu draft. Không tự tạo engine lưu nháp.
- Nếu có thao tác IAM/provider ngoài DB, không tuyên bố rollback DB có thể hoàn tác hệ thống ngoài; khảo sát contract và xử lý nhất quán tương ứng.

**Hậu điều kiện:** cấu trúc tổ chức hợp lệ, Owner có ngữ cảnh/quyền đúng, ít nhất một chức năng sẵn sàng, Overview hoạt động; không thay đổi trạng thái source/verification chỉ vì đã viết đặc tả.

## 6. UC-BCF-02 — Thiết lập và bật chức năng

**Tác nhân:** Group Owner hoặc người có Role/Permission quản trị hợp lệ cấp Group; người được giao thiết lập dữ liệu Merchant/Store thao tác đúng phạm vi.

### Luồng chính

1. Người có quyền mở quản lý chức năng và chọn nhu cầu bổ sung. Hệ thống xác định chức năng liên quan và điều kiện theo Module.
2. Trước khi kích hoạt, cung cấp hướng dẫn: chức năng giải quyết gì, quy trình vận hành, biểu mẫu liên quan, việc cần thực hiện hằng ngày, dữ liệu cần bổ sung, quy định áp dụng nếu có. Văn bản pháp luật phải được đối chiếu nguồn chính thức, tên, ngày ban hành/hiệu lực, đối tượng; không dùng ví dụ nghiên cứu chưa kiểm chứng làm luật.
3. Khi mở chức năng lần đầu mà chưa setup, người có quyền được điều hướng vào luồng setup riêng; có thể tiếp tục thiết lập chưa hoàn thành. Chức năng đơn giản có thể chỉ cần xác nhận nếu không có dữ liệu bắt buộc bổ sung.
4. Backend kiểm tra điều kiện sẵn sàng, dữ liệu, dependency thật sự và ảnh hưởng đến toàn bộ phạm vi liên quan. Người quản lý xử lý phần bị ảnh hưởng trước khi xác nhận.
5. Khi đủ điều kiện, xác nhận kích hoạt trong cấu hình Group, ghi lịch sử thay đổi; cập nhật View/Action theo quyền hiện hành.
6. Chỉ từ thời điểm hiệu lực hợp lệ, nghiệp vụ mới áp dụng các plugin bắt buộc. Không tự cấp quyền nhân viên.

### Ví dụ và ngoại lệ

Kho: hướng dẫn nhập/xuất/kiểm kê, xác định hàng theo dõi và tồn đầu kỳ, dữ liệu cần thiết theo đặc tả kho. Không suy ra tồn từ lịch sử thu chi hoặc tạo phiếu giả. Trong thời gian chuẩn bị, chức năng đang vận hành hợp lệ tiếp tục theo cấu hình cũ; không cho bypass bước kho đã có hiệu lực.

Ngân hàng: yêu cầu thông tin và kết nối hợp lệ theo nhà cung cấp, không coi số tài khoản là bằng chứng đã kết nối. Thuế: thu hồ sơ cần thiết theo nghĩa vụ và chủ thể, không bắt CCCD toàn hệ thống.

Chức năng chưa sẵn sàng: Owner cũng không được thực thi nghiệp vụ chỉ vì có quyền cao; Staff có Permission vẫn phải đợi setup hoàn tất. Không khóa mời nhân viên, thêm Merchant/Store hoặc chức năng khác chỉ vì một chức năng tùy chọn chưa setup, nếu thao tác đó đáp ứng điều kiện riêng. Quy tắc này thay thế đề xuất khóa mở rộng toàn Group.

Group là nguồn Capability duy nhất; readiness ở phạm vi dữ liệu nghiệp vụ không phải một tập Capability ghi đè của Store. Cách biểu diễn selected/ready/effective và phạm vi readiness cụ thể phải phù hợp từng Module; không tự tạo state machine tổng quát hoặc engine wizard mới.

## 7. UC-BCF-03 — Ngừng hoặc thay đổi chức năng

**Tác nhân:** người có quyền thay đổi cấu hình Group.

1. Chọn chức năng cần tắt. Backend kiểm tra quyền, scope và ảnh hưởng đến Merchant/Store trực thuộc, dependency và giao dịch chưa hoàn tất.
2. Hiển thị lý do cụ thể nếu còn nghĩa vụ, ví dụ đơn chưa thực hiện xuất tồn, phiếu kho đang xử lý, công nợ chưa xử lý theo điều kiện ngừng chức năng tương ứng.
3. Người quản lý hoàn tất hoặc xử lý hợp lệ các nghĩa vụ trước khi thử lại. V1 ưu tiên chặn tắt, không tạo trạng thái winding-down chung.
4. Khi xác nhận, backend kiểm tra lại điều kiện tại thời điểm ghi, tránh race với giao dịch phát sinh. Chỉ thay đổi cấu hình nếu hợp lệ; lưu audit trước/sau, người thực hiện, thời điểm và kết quả.
5. Tắt chức năng không xóa dữ liệu lịch sử; người có quyền vẫn xem/xuất lịch sử hợp lệ. Không phát sinh nghiệp vụ mới thuộc chức năng đã tắt.
6. Nếu cần hoàn tiền, điều chỉnh chứng từ hoặc nghĩa vụ lịch sử sau khi tắt, thực hiện theo quy tắc Module sở hữu; không cho phép tắt để né nghĩa vụ. Bật lại phải kiểm tra điều kiện setup hiện hành.

Không tự cập nhật lịch sử Order bằng cấu hình mới, không bỏ yêu cầu đã phát sinh. Cơ chế revision/snapshot, khóa, đối soát và điều kiện cụ thể thuộc thiết kế kỹ thuật/module; chưa xác lập bảng hoặc API mới.

## 8. UC-BCF-04 — Phân giải View/Action và thực thi request

**Mục tiêu:** backend chịu trách nhiệm xác định khả năng hiển thị và quyền thực thi; UI chỉ trình bày.

### Các bước xử lý logic

1. Authentication: xác thực request và danh tính.
2. Identity/WorkingContext: xác định Member, kỳ làm việc, Role và trạng thái hợp lệ.
3. Organization Scope/Authorization: xác minh Group/Merchant/Store, quyền và phạm vi tài nguyên thực tế.
4. Configuration/Readiness: đọc Capability Group, kiểm tra điều kiện sẵn sàng và nghĩa vụ nghiệp vụ liên quan.
5. View/Action hoặc Business Execution: với truy vấn giao diện, trả kết quả hiển thị được phép; với command, kiểm tra điều kiện và gọi chức năng nghiệp vụ phù hợp.

Đây là trách nhiệm logic, không bắt buộc năm gateway/filter vật lý. Tận dụng CurrentActorContext, RequirePermission, AuthorizationFence và public API hiện có khi khảo sát xác nhận phù hợp. Không tin scope/role/capability/skipInventory từ client; không dùng View/Action làm chứng cứ authorization. Mutation cần kiểm tra lại quyền/phạm vi/trạng thái theo invariant và cơ chế transaction đã duyệt.

| Tình huống | Kết quả |
| --- | --- |
| Có Capability, sẵn sàng, có Permission và scope | Trả View/Action tương ứng và cho thực thi khi đủ điều kiện |
| Có Capability, chưa sẵn sàng | Không trả Action nghiệp vụ; hướng dẫn setup cho người có quyền |
| Có Capability, thiếu Permission | Không cho thao tác; request trực tiếp bị từ chối |
| Không có Capability | Không thực thi nghiệp vụ mới, không hiển thị Action mới; lịch sử theo quy tắc riêng |
| Scope sai hoặc Member không hợp lệ | Từ chối, không lộ dữ liệu nhánh khác |
| Quyền đã đổi trong khi UI giữ View cũ | Backend từ chối thao tác không còn hợp lệ; UI tải lại View |
| Không lấy được cấu hình đáng tin cậy | Không tự giả định đã bật hoặc chuyển sang luồng đơn giản |

Một View có thể có nhiều Action, ví dụ xem sản phẩm nhưng không tạo/sửa. View/Action code là contract hiển thị, không phải Permission nội bộ. UI vận hành/Overview/session không nhận danh sách mã Permission để tự quyết định quyền. Không cần UI schema động. UI đơn giản/nâng cao dùng chung cơ chế.

Overview là trang vào mặc định; lưu chức năng gần nhất khoảng 20–30 phút để thuận tiện. Đây không phải TTL của quyền hoặc session xác thực. Khi đổi workspace, quyền/cấu hình thay đổi hoặc request bị từ chối, UI cần lấy lại View phù hợp; không bắt buộc polling/WebSocket mới. Thời lượng chính xác và cơ chế lưu chờ khảo sát.

## 9. UC-BCF-05 — Quản trị Role và thay đổi nhân viên

Giữ RBAC, Role Pool, phạm vi, immutable permission set/copy-on-write và các quy tắc delegation đã duyệt ở User Management. Không sửa quyền chỉ vì Group bật chức năng.

Màn hình quản trị Role hiển thị tên và mô tả Permission mà actor được phép quản lý. Không hiển thị code hoặc ID nội bộ; không trả danh mục quyền ngoài phạm vi. Đề xuất kỹ thuật chờ khảo sát: tham chiếu lựa chọn không tiết lộ định danh nội bộ, backend ánh xạ và kiểm tra lại quyền; không dùng tên hiển thị làm khóa, không coi tham chiếu là quyền. Ẩn mã không thay thế bảo mật backend.

Thay đổi có kế hoạch ảnh hưởng trực tiếp Role, Permission hoặc phạm vi làm việc của nhân viên yêu cầu Member bị ảnh hưởng ở trạng thái INACTIVE trước khi thực hiện thay đổi, theo luồng khóa/đổi quyền hiện hữu. Nếu Role dùng chung, xác định tất cả nhân viên chịu tác động; không sửa trực tiếp tập quyền bất biến để bypass cơ chế này. Không áp dụng cho cập nhật liên hệ thông thường, không yêu cầu toàn Group INACTIVE chỉ vì thay Capability. Khóa hoặc thu hồi khẩn cấp theo thẩm quyền không bị trì hoãn. Không tự mở khóa Member bị hạn chế bởi nguyên nhân độc lập; giữ lịch sử và quy tắc renewal/approval đã duyệt.

Member INACTIVE khác đăng xuất, WorkingContext INACTIVE và tài khoản IAM bị khóa. Không đánh đồng các trạng thái này. Backend kiểm tra lại trạng thái và quyền tại thao tác; giữ nghĩa vụ nghiệp vụ của giao dịch trước đó.

## 10. Business Plugin và tổ hợp nghiệp vụ

Modular Monolith tiếp tục là nền tảng. Module cung cấp chức năng qua public API/contract hoặc consumer-owned port, ưu tiên Service hiện hữu; không bắt buộc wrapper Plugin mới. Plugin lớn là luồng điều phối các chức năng nhỏ, không sao chép logic domain và không tự truy cập repository/entity nội bộ Module khác. Không tạo phụ thuộc vòng.

Hệ thống quyết định tổ hợp theo nghiệp vụ được yêu cầu, cấu hình Group, điều kiện sẵn sàng, phạm vi và trạng thái giao dịch. Không dựa vào nhãn người dùng nhỏ/lớn; không cho người dùng kéo thả hoặc quyết định thứ tự plugin. Không cần Plugin Marketplace, dynamic class loading, rule engine hoặc Common điều phối mọi domain trong V1.

| Module | Ví dụ chức năng tái sử dụng (không phải tên API chính thức) |
| --- | --- |
| Product | Xác minh hàng hóa/dịch vụ |
| Price & Promotion | Xác định giá và ưu đãi |
| Order | Tạo giỏ, tính lại, quản lý giao dịch |
| Stock / Inventory | Nghiệp vụ phiếu kho; kiểm tra tồn, biến động và giá vốn theo ownership |
| Finance | Thu/chi, thanh toán, công nợ và đối soát theo phạm vi |
| Accounting / Tax | Ghi sổ và quy tắc thuế áp dụng |
| Document / E-Invoice | Chứng từ, ký và hóa đơn theo quy định |
| Reporting | Tổng hợp theo nguồn dữ liệu và scope |

### Tình huống A — Thu chi độc lập

Người dùng chỉ muốn ghi tiền mặt/chuyển khoản nhận được và khoản chi. Finance thực hiện nghiệp vụ trực tiếp, lưu bằng chứng nguồn phù hợp, báo cáo dòng tiền; không yêu cầu Order, Product hay Inventory giả. Tiền vào không mặc định là doanh thu; loại trừ/định danh chuyển nội bộ theo đặc tả Finance.

### Tình huống B — Bán hàng đơn giản

Người dùng chọn sản phẩm. Backend xác minh Product và giá, tạo giỏ Order, trả phiếu tính tiền mẫu. Nếu Group không dùng kho và không có nghĩa vụ bắt buộc theo dõi, không gọi check/trừ tồn. Khi nhận tiền và xác nhận thanh toán, backend xác minh/tính lại, ghi nhận thanh toán thực tế, hoàn tất Order và cung cấp dữ liệu báo cáo doanh thu. Không gọi ghi sổ chỉ để thỏa dependency. Phiếu tính tiền mẫu không phải hóa đơn điện tử. Không tự coi giao dịch chưa thanh toán là đã nhận tiền.

### Tình huống C — Bán hàng và dịch vụ

Một Order có thể gồm xe, phụ tùng, công thay nhớt hoặc sửa chữa cùng Merchant/Store. Dịch vụ không tự làm phát sinh tồn; vật tư được theo dõi phải tuân quy tắc kho khi áp dụng. Quy trình sửa chữa kéo dài và dịch vụ đơn giản được phân tích ở Order/Service, không ép mọi dịch vụ qua work ticket. Nếu tách Merchant, không tự phát sinh Order xuyên đơn vị.

### Tình huống D — Quản trị đầy đủ

Cùng nghiệp vụ bán hàng có thể yêu cầu kiểm tra tồn, giá vốn, phê duyệt, thanh toán/công nợ, ghi sổ, chứng từ và chữ ký. Hệ thống chọn luồng tổng hợp phù hợp, kiểm tra đủ dữ liệu trước thực hiện. Không bỏ Inventory khi module lỗi nếu bắt buộc; không đánh dấu đã ghi sổ/đã ký/đã phát hành hóa đơn khi chưa có bằng chứng. Thứ tự và thời điểm thực hiện không được suy từ sơ đồ minh họa; chốt tại Module tương ứng.

## 11. Tính toàn vẹn và tích hợp

- Ưu tiên giao dịch đồng bộ trong cùng process khi cần atomicity; không mỗi plugin tự commit tùy tiện. Các thao tác ngoài hệ thống (ngân hàng, SMTP, hóa đơn) không mặc nhiên thuộc transaction DB; cần contract trạng thái, retry/idempotency và đối soát phù hợp theo Module.
- Quyền thực hiện nghiệp vụ gốc khác quyền thao tác thủ công nội bộ. Nhân viên có quyền bán hàng không nhất thiết có quyền xuất kho thủ công; luồng Order hợp lệ vẫn phải gọi Inventory bắt buộc qua contract có scope và invariant.
- Giữ bằng chứng nguồn và yêu cầu áp dụng cho giao dịch nhiều bước; không thay đổi lịch sử vì Group đổi cấu hình. Quyền actor kiểm tra theo hiện tại, nghĩa vụ giao dịch không bị xóa.
- Không đồng nhất giá bán, giá vốn, tiền thu, doanh thu, lợi nhuận và thuế. Không tự dựng số liệu thiếu.
- Không cho phép Capability tắt làm miễn nghĩa vụ pháp luật. Phần luật cần xác minh nguồn chính thống ở từng module trước khi áp dụng production.
- AI và chức năng hỗ trợ không làm gián đoạn nghiệp vụ cốt lõi nếu không phải yêu cầu bắt buộc.

## 12. Tiêu chí nghiệm thu nghiệp vụ

| ID | Tình huống | Kết quả mong đợi |
| --- | --- | --- |
| AC-01 | Đăng ký chỉ thu chi | Group/Merchant/Store và Owner hợp lệ; vào Overview thu chi, không bắt tạo kho |
| AC-02 | Thiếu điện thoại/địa chỉ | Không chặn setup cơ bản chỉ vì thiếu hai trường này |
| AC-03 | Không chọn nhu cầu hoặc không có chức năng sẵn sàng | Từ chối hoàn tất setup, trả hướng dẫn |
| AC-04 | Lỗi giữa setup hoặc gửi lại | Không tạo tổ chức dở dang/trùng; giữ dữ liệu nhập để thử lại |
| AC-05 | Group bật kho, Merchant/Store cố đặt tập Capability riêng | Không cho ghi đè tập Group |
| AC-06 | Chọn kho nhưng chưa setup | Chặn nghiệp vụ kho với mọi actor; người có quyền thấy setup |
| AC-07 | Kho chưa setup, bán hàng sẵn sàng | Bán hàng hợp lệ và mời nhân viên theo quyền vẫn hoạt động; không miễn nghĩa vụ bắt buộc |
| AC-08 | Setup kho xong, Staff có/không có quyền | Chỉ Staff đủ Permission/scope nhận View/Action và thực thi hợp lệ |
| AC-09 | Còn nghĩa vụ kho khi yêu cầu tắt | Chặn, nêu lý do; không xóa dữ liệu |
| AC-10 | Đã tắt chức năng | Không tạo nghiệp vụ mới; lịch sử giữ nguyên, truy cập theo quyền và xử lý nghĩa vụ theo module |
| AC-11 | Staff chỉ có quyền xem sản phẩm | View có Action xem, không có tạo/sửa; API tạo/sửa từ chối |
| AC-12 | UI giữ View cũ hoặc request giả scope | Backend từ chối quyền/phạm vi không còn hợp lệ |
| AC-13 | Quản trị Role | Chỉ danh mục được quản lý, tên/mô tả; không lộ code/id Permission nội bộ trên UI vận hành/quản trị |
| AC-14 | Đổi quyền có kế hoạch của Staff ACTIVE | Không thực hiện thay đổi trực tiếp; theo quy trình INACTIVE và kiểm tra toàn bộ người bị ảnh hưởng |
| AC-15 | Group đổi chức năng hợp lệ | Không mặc nhiên khóa mọi Member; kiểm tra ảnh hưởng và View mới |
| AC-16 | Bán hàng không kho | Không gọi check/trừ tồn nếu không áp dụng; giữ Order và thanh toán đúng |
| AC-17 | Bán hàng có kho bắt buộc nhưng thiếu dữ liệu/lỗi | Không fallback bỏ qua kho |
| AC-18 | Order cũ sau đổi cấu hình | Không sửa lịch sử hoặc bỏ yêu cầu đã phát sinh |
| AC-19 | Một Merchant/Store hợp lệ | Tự chọn; không tự chọn nhánh không đủ quyền |
| AC-20 | Hàng hóa và công dịch vụ cùng giao dịch | Hỗ trợ chung theo phạm vi hợp lệ; không trừ tồn dịch vụ như hàng hóa |

Đây là điều kiện nghiệm thu thiết kế, chưa có kết quả test. Kịch bản kỹ thuật, transaction concurrency, test harness và dữ liệu fixture phải xác định sau khảo sát.

## 13. Phạm vi tác động và công việc còn mở

| Phạm vi | Điều chỉnh cần khảo sát |
| --- | --- |
| Membership | getMe, tạo/cập nhật Member, Setup Wizard, Owner cấp Group, context, đổi Role; thay giả định upgrade |
| Group | Tạo từ đầu, quản lý Capability duy nhất, bật/tắt/setup và audit |
| Merchant / Store | Tạo trong nhánh hợp lệ, gợi ý tên, địa chỉ tùy chọn, thiết lập vận hành; không có tập Capability riêng |
| Authorization | View/Action, danh mục quản trị Role, Member INACTIVE, giữ RBAC |
| Invitation / Renewal / Common | Tận dụng quy trình hiện hữu; chỉ review caller và ảnh hưởng thực tế; không thiết kế lại |
| Các Module nghiệp vụ | Contract chức năng, readiness, dependency và điều kiện ngừng; phân tích theo chủ đề tiếp theo |

Chưa chốt danh sách Capability/preset, mapping Activity, exact TTL, API/DTO/schema, Permission code, cách tham chiếu quyền, revision/snapshot, phạm vi readiness chi tiết, thời điểm ghi nhận và luật áp dụng. Không tự bổ sung Entity/Module chỉ vì tên khái niệm.

Owner xác nhận hệ thống đang phát triển, chưa có khách hàng thực tế; không cần xây migration khách hàng production để giữ mô hình Merchant độc lập. Dữ liệu dev/test, migration và caller cũ vẫn phải khảo sát; không tự reset hoặc chỉnh migration đã áp dụng.

## 14. Decision Log và quy tắc ưu tiên

| Nguồn | Quyết định hiện hành / supersession |
| --- | --- |
| TL-00 / BP | ERP linh hoạt, plugin tái sử dụng, UI thích ứng, Group từ đầu |
| TL-01 / ONB-01, R01 | Tên/email; điện thoại tùy chọn; bổ sung dữ liệu theo chức năng |
| TL-01 / ONB-02–04 | Địa chỉ tùy chọn, tên gợi ý, mặc định gộp Merchant, preset |
| TL-01 / ONB-05, R02 | Rollback transaction DB, giữ draft UI |
| TL-01 / ONB-06–07 | Overview, nhớ chức năng 20–30 phút, chưa có khách hàng production |
| TL-01 / ONB-R03 + CFG-R02 | Bắt buộc chọn nhu cầu và ít nhất một chức năng sẵn sàng; phần nâng cao setup sau |
| TL-02 / CFG-R01 | Thay thế CFG-02 cũ: chỉ Group sở hữu tập Capability, không cấp dưới chọn tập con |
| TL-02 / CFG-Q02–05 | Xử lý ảnh hưởng, setup chức năng, chặn tắt khi còn nghĩa vụ, RBAC |
| TL-02 / CFG-R03 | View/Action; quản trị Role tên/mô tả, không hiển thị mã/id |
| TL-02 / CFG-R04 | Thay đổi quyền/phạm vi có kế hoạch khi Member INACTIVE, ngoại lệ khóa khẩn cấp |
| TL-02 / CFG-R05 | Kiểm soát từng chức năng, không khóa mở rộng toàn Group |
| DEC-05 lịch sử | Thay phần tạo Group khi Merchant thứ hai bằng Group từ onboarding; giữ nguyên giới hạn không liên kết tổ chức ngoài V1 |

Nếu tài liệu baseline trước đây mâu thuẫn với các quyết định trên, dùng đặc tả này cho phạm vi đã thay thế; giữ nguyên các quy tắc không bị thay đổi. Không lấy lịch sử thảo luận làm chỉ thị triển khai nếu trái quyết định cuối.

## 15. Nguồn và quy trình triển khai

- [TL-00 — Quyết định nền tảng đã thống nhất](../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-00%20%E2%80%94%20Quy%E1%BA%BFt%20%C4%91%E1%BB%8Bnh%20n%E1%BB%81n%20t%E1%BA%A3ng%20%C4%91%C3%A3%20th%E1%BB%91ng%20nh%E1%BA%A5t%20433185022afc8158b4d2d29289b260a1.md)
- [TL-01 — Setup Wizard và khởi tạo cấu trúc kinh doanh](../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-01%20%E2%80%94%20Setup%20Wizard%20v%C3%A0%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20c%E1%BA%A5u%20tr%C3%BAc%20kinh%20doa%20433185022afc8196b2ccd8d64cbf4a79.md)
- [TL-02 — Business Configuration & View Resolution](../C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md)
- [Xây Dựng quản lý hệ thống của Người Dùng](../X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md)
- [Cần thực hiện trước khi lên product ](../C%E1%BA%A7n%20th%E1%BB%B1c%20hi%E1%BB%87n%20tr%C6%B0%E1%BB%9Bc%20khi%20l%C3%AAn%20product%20433185022afc8055ba87dc7c2c552ede.md)

Owner quyết định nghiệp vụ và nghiệm thu. Antigravity khảo sát source read-only có bằng chứng revision/path trước và sau thay đổi. ChatGPT đối chiếu, lập kế hoạch delta và cập nhật tài liệu. Codex triển khai phần thiếu theo contract, migration source và test source cần thiết; không tự chạy build/test/SQL/migration/commit/push/deploy. Owner thực hiện kiểm chứng theo phạm vi được duyệt.

Review và kiểm thử User Management trước kiểm thử nghiệp vụ. Bảo mật HTTP được hoàn thiện trước production; authorization nghiệp vụ, tenant isolation và transaction integrity không được hoãn. Không coi tài liệu được biên soạn hoặc source được báo cáo là bằng chứng nghiệm thu.