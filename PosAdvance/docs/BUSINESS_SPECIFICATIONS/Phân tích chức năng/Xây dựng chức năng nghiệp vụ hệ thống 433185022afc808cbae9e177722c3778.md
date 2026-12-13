# Xây dựng chức năng nghiệp vụ hệ thống

## Đặc tả nền tảng hiện hành — 12/12/2026

Các quyết định nền tảng TL-00–03 và thiết kế được Owner ủy quyền đã tích hợp vào các Modular/Use Case gốc. Trang 00 chỉ lưu truy vết. Danh mục nghiệp vụ hiện có 10 Modular và 82 trang Use Case riêng (CAT 10, PRD 6, PRI/PRO 8, STK 7, IVT 7, ORD 9, FIN 9, TAX/ACC 11, DOC 7, EIV 8). Đã kiểm tra số lượng trang con, mã UC không trùng trong từng Modular và giữ tư liệu nghiên cứu thuế. Có thể export để Antigravity khảo sát Gap Analysis. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN; pháp lý cần kiểm chứng cấp điều khoản trước implementation pháp định/production. Không coi hoàn thành cấu trúc tài liệu là nghiệm thu source.

[00 — Business Architecture & Configuration Foundation](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/00%20%E2%80%94%20Business%20Architecture%20&%20Configuration%20Foundat%20433185022afc8177b829cebdc829d231.md)

<aside>
📌

**POSADVANCE — SALES, INVENTORY & ACCOUNTING FOUNDATION**

Trạng thái: ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED. Trang này là bản đồ nghiệp vụ và điểm điều hướng tới 10 Modular, 82 Use Case chi tiết. Đủ cấu trúc để bàn giao khảo sát Gap Analysis; chưa xác nhận implementation, pháp lý hoặc kết quả kiểm thử.

</aside>

## 1. Mục tiêu

Xây dựng nền tảng ERP linh hoạt từ sổ thu chi điện tử, POS bán hàng và dịch vụ đến quản trị kho, công nợ, kế toán, chứng từ, hóa đơn điện tử và AI. Người dùng chọn nhu cầu thực tế, mở rộng trên cùng dữ liệu; không bắt buộc toàn bộ chức năng, không phân loại cứng tài khoản theo quy mô. Dữ liệu truy xuất được từ giao dịch đến báo cáo và sổ sách khi áp dụng.

## 2. Kiến trúc và nguyên tắc chung

- Modular Monolith: posadvance-platform; Java/Spring Boot, PostgreSQL, JPA/Hibernate, Flyway; xác minh công nghệ và version trên source thực tế.
- Group → Merchant → Store được tạo ngay từ Setup Wizard. Group sở hữu duy nhất tập Capability; Merchant/Store tuân theo, có dữ liệu và thiết lập vận hành riêng. Backend kiểm tra identity, WorkingContext, Permission, scope, Capability và readiness trước thực thi. View/Action do backend phân giải, không phải bằng chứng cấp quyền.
- Catalog SYSTEM/MERCHANT, danh mục phẳng, Store kế thừa trực tiếp; tồn kho và giao dịch riêng theo Store. Không chia sẻ catalog xuyên Merchant.
- Mỗi domain chịu trách nhiệm dữ liệu nghiệp vụ của mình; giao tiếp qua public Module API hoặc consumer-owned port, không phụ thuộc vòng. Module cung cấp chức năng tái sử dụng (Business Plugin), ưu tiên Service/API hiện có. Luồng tổng hợp gọi các chức năng nhỏ theo request, cấu hình Group, readiness, scope và trạng thái giao dịch. Hệ thống tự chọn tổ hợp; người dùng không sắp xếp plugin. Không tạo engine tổng quát, marketplace, dynamic loading hoặc wrapper bắt buộc.
- Ưu tiên giao dịch đồng bộ trong cùng process khi cần atomicity; chỉ sử dụng hạ tầng bất đồng bộ khi có nhu cầu thực tế.
- Giá bán, giá vốn, tiền thu, doanh thu, lợi nhuận và thuế là các khái niệm khác nhau. Không lấy dữ liệu hiện tại để ghi đè lịch sử. Không tạo chứng từ hay số liệu giả. Bật/tắt chức năng phải xử lý ảnh hưởng, chặn tắt nếu còn nghĩa vụ; lịch sử và nghĩa vụ vẫn được bảo toàn. Không dùng cấu hình để miễn nghĩa vụ pháp luật. Module xác định điều kiện setup và ngừng chức năng của mình; không yêu cầu mọi chức năng tùy chọn sẵn sàng mới được dùng chức năng khác.
- OWNER DECIDES BUSINESS — AGENT IMPLEMENTS — DEVELOPER VERIFIES. Không tự triển khai hoặc chạy build/test/migration.

## 3. Bản đồ phân hệ

| Phân hệ / phạm vi | Vai trò tổng quan |
| --- | --- |
| Category | Phân loại hàng hóa theo danh mục kinh doanh |
| Product | Catalog hàng hóa và dịch vụ, một Category, mã tùy chọn, đơn vị tính, tracking, phân loại tài sản khi áp dụng và lựa chọn VAT |
| Price & Promotion | Giá niêm yết, gợi ý giá theo giá nhập, bảng giá và chương trình ưu đãi |
| Stock | Nghiệp vụ nhập, xuất, chuyển, kiểm kê, trả hàng và nguồn gốc lô |
| Inventory | Số lượng, giá trị tồn kho, lô, biến động và bằng chứng giá vốn |
| Order | Giao dịch bán hàng, giá chốt, chiết khấu, thuế và trạng thái thực hiện |
| Finance & Payment | Thu, chi, thanh toán, hoàn tiền và đối soát dòng tiền |
| Accounting & Tax | Ghi sổ, kỳ kế toán, tổng hợp số liệu và báo cáo thuế |
| Document | Mẫu chứng từ, hồ sơ, phiên bản, lưu trữ và tính vẹn toàn |
| E-Invoice | Phát hành, tiếp nhận, đối soát, điều chỉnh và tích hợp hóa đơn điện tử |

Tên các trang con biểu thị phạm vi thảo luận, không xác lập số lượng module vật lý. Policy, Workflow, Reporting và Tax được xem xét theo dependency; không tự tạo module mới.

## 4. Vòng đời nghiệp vụ tổng thể

```
Category → Product → Price & Promotion
              │
Stock → Inventory (số lượng, giá trị, lô)
              │
           Order ↔ Finance & Payment
              │
      Accounting & Tax / E-Invoice
              │
    Document + Báo cáo, đối soát
```

Sơ đồ minh họa quan hệ nghiệp vụ, không phải chiều import Java, chuỗi bắt buộc hay thứ tự ghi nhận. Thu chi độc lập không cần Order/Product/kho giả. Bán hàng đơn giản tạo giỏ, trả phiếu tính tiền mẫu, xác nhận tiền thực thu và hoàn tất Order; không check/trừ tồn hoặc ghi sổ nếu không áp dụng. Bán hàng và công dịch vụ có thể cùng Order trong Merchant/Store. Quản trị đầy đủ gọi các bước kho, giá vốn, phê duyệt, thanh toán, ghi sổ, chứng từ khi bắt buộc. Không fallback bỏ qua bước bắt buộc do lỗi hoặc thiếu dữ liệu. Thời điểm xuất kho, ghi nhận doanh thu, thanh toán, lập hóa đơn và phát hành chứng từ cần phân tích theo từng nghiệp vụ.

## 5. Quy tắc xuyên phân hệ và nội dung cần xác minh

- Phân biệt danh mục kinh doanh và loại tài sản theo mục đích sử dụng; chuyển đổi mục đích sử dụng hàng hóa.
- Đơn vị cơ sở cố định; quy đổi theo quy cách và chứng cứ lô; SKU/barcode nullable, unique trong Merchant khi có giá trị. Tách FEFO/FIFO xuất hàng vật lý khỏi valuation; phương pháp giá vốn theo chính sách hợp lệ và source review tại Inventory.
- Theo TL-03: giá nhập khi tạo Product là giá trước VAT, lớn hơn 0; hàng tặng qua Promotion. Giá vốn chỉ là căn cứ gợi ý giá, không tự thay giá bán. Người dùng chọn VAT từ danh mục hệ thống hợp lệ; backend tính và xác minh số liệu, UI hỗ trợ preview/hiển thị. Giữ snapshot giá, ưu đãi, thuế và quy đổi giao dịch. Công thức thuế theo phương pháp và quy định đã xác minh.
- Thời điểm xác nhận nghiệp vụ, thu tiền, thực xuất kho, ghi sổ và hóa đơn; trả hàng, hoàn tiền và điều chỉnh.
- Chủ thể kinh doanh/kế toán, chế độ kế toán và phương pháp thuế; phân biệt doanh nghiệp và hộ kinh doanh.
- Tính vẹn toàn, lịch sử chứng từ, kỳ kế toán và đối soát giữa các nguồn.

## 6. Trạng thái tài liệu và phạm vi

APPROVED: quyết định Owner đã xác nhận. EXISTING_IMPLEMENTATION: có bằng chứng source, ghi rõ mức xác minh. RECOMMENDED: đề xuất. NEEDS_DECISION: chưa chốt. KNOWN_TECHNICAL_DEBT: hạn chế đã nhận diện.

Nguồn chính: bản nội dung Owner gửi ngày 11/12/2026 (Category & Product, Pricing, Promotion, Inventory, Accounting, Document, E-Invoice). Các ví dụ tài khoản, biểu mẫu, mức VAT, giới hạn khuyến mại, kỳ thuế và thủ tục hóa đơn trong nguồn là đầu mục nghiên cứu; chưa đối chiếu văn bản chính thống, hiệu lực và đối tượng áp dụng. Không dùng làm quy tắc production. Không coi mô tả source lịch sử là bằng chứng source hiện hành.

Tham chiếu thiết kế nền tảng: [Xây Dựng quản lý hệ thống của Người Dùng](X%C3%A2y%20D%E1%BB%B1ng%20qu%E1%BA%A3n%20l%C3%BD%20h%E1%BB%87%20th%E1%BB%91ng%20c%E1%BB%A7a%20Ng%C6%B0%E1%BB%9Di%20D%C3%B9ng%20432185022afc80ca8f8fdec7a721bc7b.md) · [Theo Dõi Công Việc](https://app.notion.com/p/Theo-D-i-C-ng-Vi-c-430185022afc80528c15d1243fe575ce?pvs=21).

## 7. Các trang phân hệ

Mỗi Modular chứa mục tiêu, Business Rules, ownership, dữ liệu logic, phụ thuộc, danh mục Use Case và tư liệu nghiên cứu. Tổng cộng 82 trang Use Case riêng, theo cấu trúc 9 mục như User Management. API, DTO, Entity và Service/Repository là contract logic cần đối chiếu source trước implementation; không tự xác lập schema vật lý. Inventory dùng IVT-01–07, Invitation giữ INV-01–07; giữ INV-BR cho Business Rules Inventory. Agent đọc Modular chịu trách nhiệm và UC liên quan, không dùng trang 00 hay thảo luận lịch sử thay đặc tả hiện hành.

[01 · Modular Category](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md)

[02 · Modular Product](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md)

[03 · Modular Price & Promotion](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md)

[04 · Modular Stock](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md)

[05 · Modular Inventory](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md)

[06 · Modular Order](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md)

[07 · Finance & Payment — Phạm vi liên quan](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md)

[08 · Modular Accounting & Tax](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md)

[09 · Modular Document](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md)

[10 · E-Invoice — Phạm vi hóa đơn điện tử](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md)

## 8. Các vấn đề về thuế mà tôi đã tìm hiểu — điều hướng tư liệu

<aside>
📚

**ĐÃ PHÂN BỔ TƯ LIỆU VỀ CÁC MODULAR — 11/12/2026**

Toàn bộ nội dung nghiên cứu gốc trước đây đặt tại trang tổng quan đã được chuyển theo chủ đề vào mục “Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan” của các trang tương ứng. Các đoạn liên phân hệ được sao chép thêm tại nơi cần sử dụng để đọc tại chỗ. Giữ nguyên nội dung, ví dụ, công thức và ký hiệu trích dẫn gốc; chỉ điều chỉnh trình bày và ghi chú phạm vi. Đây là tư liệu chưa kiểm chứng độc lập về pháp lý, không phải yêu cầu triển khai đã phê duyệt.

</aside>

| Trang phân hệ | Tư liệu nghiên cứu tại chỗ |
| --- | --- |
| [01 · Modular Category](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/01%20%C2%B7%20Modular%20Category%20433185022afc817289dec631d2f884e5.md) | Phân biệt danh mục kinh doanh và loại tài sản kế toán. |
| [02 · Modular Product](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/02%20%C2%B7%20Modular%20Product%20433185022afc81658667e1cdcedd4031.md) | P1 toàn văn: loại tài sản, SKU/Barcode, VAT theo SKU, đơn vị tính và quy đổi. |
| [03 · Modular Price & Promotion](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/03%20%C2%B7%20Modular%20Price%20&%20Promotion%20433185022afc81e1b036dfc45bcaafd2.md) | P2–P3 toàn văn: bóc tách VAT, giá niêm yết, pricebook, khuyến mại, giảm giá, điểm thưởng, ví dụ hạch toán. |
| [04 · Modular Stock](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/04%20%C2%B7%20Modular%20Stock%20433185022afc81c19666e3fd68fb6649.md) | Trích P1/P4 và hóa đơn đầu vào: chuyển mục đích, quy đổi, lô, nhập/xuất, kiểm kê, đối soát phiếu nhập. |
| [05 · Modular Inventory](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/05%20%C2%B7%20Modular%20Inventory%20433185022afc81e1b71edbf782a52b1f.md) | P4 toàn văn: quản lý lô, FEFO, phương pháp giá xuất kho, chứng từ; trích P1/P5 về quy đổi và sổ kho. |
| [06 · Modular Order](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/06%20%C2%B7%20Modular%20Order%20433185022afc81598482dfe0280b4dfa.md) | Trích VAT theo SKU, giá và khuyến mại tại POS, thời điểm lập và điều chỉnh hóa đơn. |
| [07 · Finance & Payment — Phạm vi liên quan](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/07%20%C2%B7%20Finance%20&%20Payment%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20li%C3%AAn%20quan%20433185022afc8140a5c2fa31428d5310.md) | Trích giá thu, công nợ, phiếu thu/chi, điểm thưởng và đối soát mua hàng. |
| [08 · Modular Accounting & Tax](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/08%20%C2%B7%20Modular%20Accounting%20&%20Tax%20433185022afc81e5be1bdd4b9e58e547.md) | P5 và Accounting toàn văn: COA, bút toán, thuế, báo cáo, kỳ kế toán, khóa sổ; kèm trích P1–P4 và E-Invoice. |
| [09 · Modular Document](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/09%20%C2%B7%20Modular%20Document%20433185022afc81718d4aed4b61502ca1.md) | Document toàn văn: mẫu biểu, tính vẹn toàn, chứng từ điện tử, XML/PDF, hash và điều chỉnh. |
| [10 · E-Invoice — Phạm vi hóa đơn điện tử](X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng/10%20%C2%B7%20E-Invoice%20%E2%80%94%20Ph%E1%BA%A1m%20vi%20h%C3%B3a%20%C4%91%C6%A1n%20%C4%91i%E1%BB%87n%20t%E1%BB%AD%20433185022afc815093fbee458271bfe2.md) | Toàn văn nghiên cứu hóa đơn đầu ra/đầu vào, thời điểm lập, sai sót, ký số, cấp mã, tích hợp T-VAN. |

Bản đầy đủ theo nhóm: P1 tại Product; P2 và P3 tại Price & Promotion; P4 tại Inventory; P5 và phần Accounting tại Accounting & Tax; phần Document tại Document; cả hai phần hóa đơn điện tử tại E-Invoice. Không cần quay về trang tổng quan để đọc nội dung nghiên cứu chi tiết.

Việc phân bổ tư liệu là thao tác lưu nguồn lịch sử; các đặc tả Modular/Use Case hiện hành đã được biên soạn riêng theo TL-00–03 và thiết kế được Owner ủy quyền. Tư liệu không thay thế Business Rules hiện hành hoặc xác nhận tuân thủ thuế. Các trích dẫn dạng số trong nguồn chưa có danh mục tài liệu đầy đủ; cần đối chiếu văn bản chính thức, thời điểm hiệu lực và đối tượng áp dụng ở giai đoạn phân tích từng phân hệ.