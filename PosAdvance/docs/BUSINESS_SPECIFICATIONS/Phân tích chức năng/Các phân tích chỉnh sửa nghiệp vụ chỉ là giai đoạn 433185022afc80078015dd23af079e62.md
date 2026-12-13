# Các phân tích chỉnh sửa nghiệp vụ chỉ là giai đoạn phân tích trước khi vào trang tài liệu phân tích chính

<aside>
🧭

**POSADVANCE — PHÒNG THẢO LUẬN NGHIỆP VỤ**

Đây là nơi Owner và ChatGPT cùng xây dựng, phản biện và chốt thiết kế. Không phải nguồn chỉ thị triển khai source. Nội dung đã chốt chỉ trở thành đặc tả chính thức sau khi được biên soạn và chuyển vào tài liệu chính tương ứng.

</aside>

## 1. Quy trình làm việc

1. Mở một trang con cho một chủ đề có phạm vi rõ ràng. ChatGPT trình bày cơ sở nghiệp vụ, phương án, ví dụ, tác động và đặt câu hỏi có mã.
2. Owner trả lời ngay dưới từng câu hỏi trong Notion hoặc trong chat. ChatGPT đọc lại câu trả lời, phản biện và ghi nhận chính xác; không tự điền câu trả lời thay Owner.
3. Nếu còn mâu thuẫn, bổ sung câu hỏi tiếp nối ngay tại chủ đề. Không hỏi lại quyết định đã chốt nếu không xuất hiện vấn đề mới.
4. Khi đủ điều kiện, ChatGPT tổng hợp quyết định, quy tắc, ngoại lệ, phần còn mở và trình Owner xác nhận đóng chủ đề. Sau đó mở chủ đề tiếp theo.
5. Khi đủ một cụm chủ đề, sửa trực tiếp mục nghiệp vụ, Business Rules, luồng, contract và test kỳ vọng của Modular/Use Case gốc; bổ sung UC mới nếu chức năng chưa có, đánh dấu SUPERSEDED với UC ngừng áp dụng. Không tạo tài liệu chính song song; trang 00 hiện có giữ làm bản lưu truy vết. Giữ lịch sử thảo luận và liên kết nguồn.
6. Owner xuất tài liệu chính và các thảo luận cần thiết vào repository. Antigravity khảo sát source theo phạm vi; ChatGPT đối chiếu và lập kế hoạch; Codex triển khai delta; Owner review và kiểm thử.

## 2. Trạng thái thảo luận

| Trạng thái | Ý nghĩa |
| --- | --- |
| OPEN | Đang đặt câu hỏi, chờ Owner trả lời |
| REVIEW | Đã có câu trả lời, đang đối chiếu và phản biện |
| CLOSED | Owner đã chốt chủ đề; không đồng nghĩa đã triển khai |
| PROMOTED | Quyết định đã được đưa vào đặc tả chính và có liên kết |
| REOPENED | Có bằng chứng hoặc yêu cầu mới cần xem lại quyết định cũ |

## 3. Mẫu bắt buộc cho từng trang chủ đề

- Phạm vi và mục tiêu; tài liệu liên quan; trạng thái.
- Bối cảnh thực tế và cơ sở lý thuyết vừa đủ để hiểu quyết định.
- Quyết định đã có, không hỏi lại; ghi rõ quyết định bị thay thế.
- Các câu hỏi đánh mã theo chủ đề. Mỗi câu có tình huống, vấn đề, phương án và hệ quả; đề xuất của ChatGPT chỉ là đề xuất.
- **Owner trả lời:** vùng riêng có thể chỉnh sửa trực tiếp.
- **ChatGPT review:** đánh giá nhất quán, ngoại lệ, phụ thuộc, câu hỏi bổ sung.
- Kết luận đã duyệt: quy tắc, ví dụ, trường hợp không hợp lệ, phạm vi tác động và điều kiện nghiệm thu.
- Checklist đóng chủ đề, liên kết tài liệu chính sau khi chuyển.

## 4. Chuẩn chất lượng và nguồn sự thật

Đơn giản hóa kiến trúc, không đơn giản hóa đặc tả. Tài liệu chính phải đủ để người chưa tham gia hội thoại hiểu đúng, không cần suy diễn. Các thảo luận là nguồn giải thích bổ sung, không được ghi đè đặc tả đã duyệt. Nếu có mâu thuẫn hoặc chưa chốt, Agent phải nêu ra thay vì tự quyết định. Ưu tiên reuse, extend, refactor khi cần, create sau cùng; không tạo engine/abstraction không cần thiết. Không tự build/test/migration hoặc deploy.

Nguồn chính: [Xây Dựng quản lý hệ thống của Người Dùng](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md) · [Xây dựng chức năng nghiệp vụ hệ thống](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md) · [Cần thực hiện trước khi lên product ](C%E1%BA%A7n%20th%E1%BB%B1c%20hi%E1%BB%87n%20tr%C6%B0%E1%BB%9Bc%20khi%20l%C3%AAn%20product%20433185022afc8055ba87dc7c2c552ede.md).

## 5. Lộ trình chủ đề

| Mã | Chủ đề | Thứ tự dự kiến |
| --- | --- | --- |
| TL-00 | Tổng hợp các quyết định nền tảng đã thống nhất | PROMOTED |
| TL-01 | Setup Wizard và khởi tạo cấu trúc kinh doanh | PROMOTED |
| TL-02 | Group Capability duy nhất, setup chức năng và View/Action | PROMOTED |
| TL-03 | Category, Product và Service | OPEN — Chủ đề đang thảo luận |
| TL-04 | Price & Promotion | Tiếp theo |
| TL-05 | Stock & Inventory | Tiếp theo |
| TL-06 | Order & Service Lifecycle, tổ hợp plugin | Tiếp theo |
| TL-07 | Finance & Payment | Tiếp theo |
| TL-08 | Accounting, Tax, Document, E-Invoice | Tiếp theo |
| TL-09 | Đối chiếu tác động User Management và lập kế hoạch delta | Khi đủ thiết kế và bằng chứng source |

Lộ trình có thể tách nhỏ theo câu hỏi thực tế, không tạo trước hàng loạt trang trống. Mỗi lần tập trung một chủ đề; đóng chủ đề khi Owner xác nhận, không tự đóng vì đã có đề xuất.

## 6. Các trang thảo luận

[TL-00 — Quyết định nền tảng đã thống nhất](C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-00%20%E2%80%94%20Quy%E1%BA%BFt%20%C4%91%E1%BB%8Bnh%20n%E1%BB%81n%20t%E1%BA%A3ng%20%C4%91%C3%A3%20th%E1%BB%91ng%20nh%E1%BA%A5t%20433185022afc8158b4d2d29289b260a1.md)

[TL-01 — Setup Wizard và khởi tạo cấu trúc kinh doanh](C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-01%20%E2%80%94%20Setup%20Wizard%20v%C3%A0%20kh%E1%BB%9Fi%20t%E1%BA%A1o%20c%E1%BA%A5u%20tr%C3%BAc%20kinh%20doa%20433185022afc8196b2ccd8d64cbf4a79.md)

[TL-02 — Business Configuration & View Resolution](C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-02%20%E2%80%94%20Business%20Configuration%20&%20View%20Resolution%20433185022afc8188a20bf57a9c4a5ae8.md)

[TL-03 — Category, Product & Service](C%C3%A1c%20ph%C3%A2n%20t%C3%ADch%20ch%E1%BB%89nh%20s%E1%BB%ADa%20nghi%E1%BB%87p%20v%E1%BB%A5%20ch%E1%BB%89%20l%C3%A0%20giai%20%C4%91o%E1%BA%A1n/TL-03%20%E2%80%94%20Category,%20Product%20&%20Service%20433185022afc819294e1df1aba47b3af.md)