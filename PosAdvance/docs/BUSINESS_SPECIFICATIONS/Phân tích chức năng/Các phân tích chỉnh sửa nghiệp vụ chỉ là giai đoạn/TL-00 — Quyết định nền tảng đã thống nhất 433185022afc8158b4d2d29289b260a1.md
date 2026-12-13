# TL-00 — Quyết định nền tảng đã thống nhất

## PROMOTED — 12/12/2026

Đã biên soạn vào [00 — Business Architecture & Configuration Foundation](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/00%20%E2%80%94%20Business%20Architecture%20&%20Configuration%20Foundat%20433185022afc8177b829cebdc829d231.md). CFG-02 lịch sử về lựa chọn tập con tại Merchant/Store bị thay thế bởi CFG-R01 TL-02: Group là nguồn Capability duy nhất. Giữ nguyên nội dung dưới để truy vết. Bản biên soạn chờ Owner rà soát; chưa triển khai.

Trạng thái: PROMOTED về định hướng đã thống nhất (bản biên soạn chờ rà soát). Không phải phê duyệt implementation. Các chi tiết còn mở chuyển sang chủ đề tương ứng.

## 1. Định vị sản phẩm

Một cô bán tạp hóa có thể sử dụng PosAdvance như một cuốn sổ thu chi điện tử. Một chú sửa xe có thể sử dụng nó như phần mềm bán hàng và quản lý dịch vụ. Khi quy mô kinh doanh lớn hơn, họ có thể từng bước sử dụng kho, công nợ, kế toán, chứng từ và AI mà không phải chuyển sang một hệ thống hoàn toàn khác.

ERP linh hoạt từ nhu cầu thực tế của người dùng, thay vì bắt người dùng học cách vận hành ERP. Đăng ký đơn giản; cấu hình nâng cao có thể tinh chỉnh sau. Cùng kiến trúc, không chia source theo quy mô khách hàng.

## 2. Quyết định tổ chức và cấu hình

- Group tạo ngay trong Setup Wizard đối với đăng ký mới. Group là Cấu hình hệ thống, lưu chức năng lựa chọn và hoạt động kinh doanh chung; thay thế quy tắc DEC-05 tạo Group khi có Merchant thứ hai đối với onboarding mới. Dữ liệu cũ chưa có phương án migration được duyệt.
- Merchant là Cấu hình kinh doanh: sở hữu phạm vi Category/Product/Service và chính sách kinh doanh; có Activity riêng. Store là Điểm kinh doanh, phạm vi phát sinh Order, Inventory, Stock, chứng từ giao dịch tại địa điểm. Module sở hữu dữ liệu, không nhét các bản ghi nghiệp vụ vào Entity tổ chức.
- Group là tập chức năng tối đa và cấu hình mặc định. Merchant chưa cấu hình riêng kế thừa Group; có cấu hình riêng chỉ chọn trong tập Group. Store kế thừa Merchant hoặc lựa chọn trong tập hiệu lực của Merchant. Đây là quyết định CFG-02 cuối cùng, thay thế đề xuất ghi đè vượt Group. Không cần cơ chế Mandatory Policy riêng chỉ để giải quyết CFG-02.
- Activity hiện hữu dùng để gợi ý, không tự cấp quyền hay bắt buộc bật chức năng. Owner chọn nhu cầu. Cho phép gộp hoặc tách Merchant hàng hóa/dịch vụ tại onboarding; không mặc định cho phép thay đổi binding của dữ liệu lịch sử.
- UI đơn giản gọi Group là Cấu hình hệ thống, Merchant là Cấu hình kinh doanh, Store là Điểm kinh doanh. UI nâng cao có thể dùng tên kỹ thuật. Không đổi quyền hoặc dữ liệu khi đổi cách trình bày.
- Setup không bắt buộc CCCD ở mức cơ bản; nhập thông tin cá nhân, tên cửa hàng, địa chỉ, chọn Activity và chức năng. Hệ thống đề xuất Merchant/Store. Sau đăng nhập tự chọn Merchant/Store nếu chỉ có một lựa chọn hợp lệ; nhiều lựa chọn thì để người dùng chọn.

## 3. Quyết định thực thi nghiệp vụ

- Module cung cấp chức năng tái sử dụng (Business Plugin); tận dụng service/public API hiện hữu. Plugin tổng hợp gọi các plugin nhỏ để thực hiện nghiệp vụ đầy đủ. Hệ thống tự xác định cách thực thi, người dùng không tự sắp xếp plugin. Không xây engine tổng quát hay dynamic loading nếu không cần.
- Request đi qua xác thực, danh tính/WorkingContext, quyền và scope, cấu hình hiệu lực, thực thi nghiệp vụ phù hợp. Đây là các bước logic, không bắt buộc là gateway/filter vật lý.
- Capability xác định chức năng tổ chức sử dụng; Permission xác định quyền thao tác; View là kết quả hiển thị theo cả hai và phạm vi hiện hành. Không thay RBAC bằng View.
- Hàng hóa và dịch vụ có thể cùng tồn tại; quản lý kho tùy chọn. Finance có thể hoạt động độc lập không tạo Order giả. Không cần kích hoạt toàn bộ kế toán mới bán được hàng.
- Ví dụ cô tạp hóa: tạo giỏ bằng Product/Order, trả phiếu tính tiền mẫu về UI, nhận tiền rồi xác nhận thanh toán; backend tính và ghi nhận giao dịch, tiền thực thu, dữ liệu báo cáo ngày; không gọi check/trừ tồn hoặc ghi sổ nếu không áp dụng. Phiếu mẫu không phải hóa đơn điện tử.
- Ví dụ chú Hùng: bán phụ tùng và công sửa chữa có thể chung Merchant/Store; dịch vụ không tự trừ tồn, vật tư có theo dõi kho thì áp dụng quy tắc kho. Tách Merchant thì không mặc định chia sẻ catalog/kho hoặc đơn xuyên Merchant.
- Doanh nghiệp chuyên nghiệp: tổ hợp được hệ thống chọn có thể gồm tồn kho, giá vốn, phê duyệt, thanh toán, ghi sổ, chứng từ/chữ ký; thiếu dữ liệu bắt buộc không được fallback sang bán đơn giản. Thứ tự và thời điểm từng bước cần đặc tả theo nghiệp vụ.
- Thay đổi cấu hình không xóa lịch sử hoặc bỏ nghĩa vụ phát sinh. Không đồng nhất tiền thu với doanh thu, không tự tạo số liệu lịch sử. Nghĩa vụ pháp luật không được miễn bởi cấu hình tắt.

## 4. Phạm vi triển khai và kiểm chứng

Giữ User Management Foundation; chỉ điều chỉnh phần thật sự cần, đặc biệt onboarding Group mặc định, cấu hình, View và caller phụ thuộc mô hình Merchant độc lập. Antigravity khảo sát source read-only; ChatGPT đối chiếu, lập kế hoạch; Codex triển khai delta; Owner nghiệm thu. Chưa xác minh source mới nhất; không khẳng định thay đổi là nhỏ về số file hoặc thời gian.

Bảo mật HTTP hoàn thiện trước public; phân quyền nghiệp vụ và tenant isolation không hoãn. Review/test User Management trước test nghiệp vụ.

## 5. Các chi tiết chưa chốt

TL-01: trường bắt buộc, tên gợi ý, Activity mapping, xác nhận setup, phục hồi lỗi, legacy. TL-02: biểu diễn inherit vs cấu hình riêng rỗng, vòng đời cấu hình, View/action, revision. TL-03 trở đi: từng chức năng và quy tắc dữ liệu, transaction, thời điểm ghi nhận, pháp lý. Không coi các chi tiết này đã được duyệt.

## 6. Chuyển tài liệu chính

- [x]  Biên soạn đặc tả nền tảng sau khi đủ các chủ đề liên quan.
- [ ]  Owner duyệt tài liệu chính.
- [x]  Liên kết tới tài liệu đã cập nhật; ghi lịch sử supersession.