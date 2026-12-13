# 09 · Modular Document

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Document quản lý mẫu biểu, hồ sơ gốc, snapshot, phát hành, ký và lưu trữ có truy vết. Không sở hữu tính toán số liệu nghiệp vụ hoặc tự xác nhận pháp lý.

## 2. Business Rules

- DOC-BR-01: template hệ thống theo chế độ/phiên bản đã xác minh; doanh nghiệp tùy biến logo/metadata hợp lệ, không bỏ trường bắt buộc. Group tuân chuẩn hệ thống; phạm vi template theo chủ thể/nghiệp vụ, không override Capability. Không bắt mọi mô hình xuất toàn bộ chứng từ nâng cao.
- DOC-BR-02: source module cung cấp dữ liệu đã xác nhận và chứng cứ; Document render từ snapshot, không tự tính lại giá, VAT, tồn, journal. Phiếu tính tiền mẫu phân biệt chứng từ chính thức, không giả chữ ký/mã CQT.
- DOC-BR-03: draft có thể chỉnh metadata được phép; issued/approved/signed theo lifecycle không sửa đè nội dung gốc. Version, sourceRef, templateRevision, serial/number nếu áp dụng, actor/time và quan hệ correction. Cấp số theo quy tắc, concurrency/idempotency, không tự tái dùng số đã phát hành.
- DOC-BR-04: lưu file gốc và metadata, hash SHA-256 kiểm tra toàn vẹn, chữ ký số xác minh theo loại chứng từ; hash không phải mã hóa/chữ ký và không chống sửa nếu kẻ có quyền sửa cả hash. Kiểm soát truy cập, mã hóa phù hợp, audit, storage immutable/backup theo yêu cầu. Không tuyên bố hợp pháp chỉ vì có hash.
- DOC-BR-05: ký/phát hành chỉ khi có đủ điều kiện và evidence; provider timeout giữ pending/unknown, reconcile; không fake signed. Không nhúng secret vào file/log. CQT/Invoice là module sở hữu trạng thái hóa đơn, Document chỉ lưu hồ sơ.
- DOC-BR-06: sai sót sau phát hành dùng hồ sơ điều chỉnh/thay thế/hủy theo nghiệp vụ và luật; giữ original, liên kết và lý do. Không sửa trực tiếp file gốc. Retention theo quy định/chủ thể, legal hold nếu cần; không hard delete tùy ý.
- DOC-BR-07: scope và permission kiểm tra trước query/download/render; link tải có kiểm soát, không public tùy tiện; không lộ giá vốn trên chứng từ khách. Tắt chức năng không xóa hồ sơ hoặc nghĩa vụ.

## 3. Dữ liệu logic và contract

DocumentTemplate/revision, BusinessDocument/id/type/source/scope/status/number/issuedAt, snapshot, file artifact metadata/hash/signature evidence, correction link/audit. Reuse template/BusinessDocument hiện có nếu phù hợp. Stock/Finance/Order/Accounting/Invoice gọi public contract create/render/issue/store/verify/download; không import Entity/Repository chéo. External storage/signing dùng evidence và retry idempotent; metadata/file inconsistency phải reconcile, không báo issued trước thành công.

## 4. Danh sách Use Case

7 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| DOC-01 | [DOC-01 — Quản trị mẫu](09%20%C2%B7%20Modular%20Document/DOC-01%20%E2%80%94%20Qu%E1%BA%A3n%20tr%E1%BB%8B%20m%E1%BA%ABu%20433185022afc81e985b7d7e3f2867b3c.md) |
| DOC-02 | [DOC-02 — Lập hồ sơ từ source](09%20%C2%B7%20Modular%20Document/DOC-02%20%E2%80%94%20L%E1%BA%ADp%20h%E1%BB%93%20s%C6%A1%20t%E1%BB%AB%20source%20433185022afc81e88ff8dca19b4b255e.md) |
| DOC-03 | [DOC-03 — Xác nhận, ký và phát hành](09%20%C2%B7%20Modular%20Document/DOC-03%20%E2%80%94%20X%C3%A1c%20nh%E1%BA%ADn,%20k%C3%BD%20v%C3%A0%20ph%C3%A1t%20h%C3%A0nh%20433185022afc81b1b674c74df4549f4d.md) |
| DOC-04 | [DOC-04 — Tra cứu/tải/in và kiểm tra toàn vẹn](09%20%C2%B7%20Modular%20Document/DOC-04%20%E2%80%94%20Tra%20c%E1%BB%A9u%20t%E1%BA%A3i%20in%20v%C3%A0%20ki%E1%BB%83m%20tra%20to%C3%A0n%20v%E1%BA%B9n%20433185022afc818c86dbc26e43958056.md) |
| DOC-05 | [DOC-05 — Điều chỉnh/thay thế](09%20%C2%B7%20Modular%20Document/DOC-05%20%E2%80%94%20%C4%90i%E1%BB%81u%20ch%E1%BB%89nh%20thay%20th%E1%BA%BF%20433185022afc81e5b55ac5342dc6f675.md) |
| DOC-06 | [DOC-06 — Lưu trữ và đối soát](09%20%C2%B7%20Modular%20Document/DOC-06%20%E2%80%94%20L%C6%B0u%20tr%E1%BB%AF%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81a09e58d393d7fa6849.md) |
| DOC-07 | [DOC-07 — Hồ sơ hóa đơn](09%20%C2%B7%20Modular%20Document/DOC-07%20%E2%80%94%20H%E1%BB%93%20s%C6%A1%20h%C3%B3a%20%C4%91%C6%A1n%20433185022afc81179660fd324018005e.md) |

## 5. Nguồn và giới hạn

Tư liệu Owner Điều 16/17 Luật Kế toán, TT99 và mẫu 01-VT/02-VT/05-VT/01-TT/02-TT cần xác minh chế độ, yêu cầu chữ ký và retention. Thiết kế được ủy quyền, source audit DocumentTemplate/BusinessDocument/storage/signing và test chưa thực hiện. Không khẳng định WORM hoặc compliance chỉ từ hash.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Giữ nguyên tư liệu nguồn. Hash không đồng nghĩa mã hóa hay chữ ký; chỉ là cơ chế phát hiện thay đổi trong điều kiện phù hợp, không tự bảo đảm chống can thiệp DB. Nội dung pháp lý và thời hạn lưu trữ cần đối chiếu.

</aside>

### Modular Document — Mẫu biểu và vẹn toàn (toàn văn)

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

### Trích P4 — Bộ chứng từ kho

- **Bộ chứng từ kho điện tử chuẩn mực**:
    - **Phiếu nhập kho (Mẫu 01-VT)**: Chi tiết mã hàng, số lô, số lượng chứng từ, số lượng thực nhập, đơn giá và thành tiền[4].
    - **Phiếu xuất kho (Mẫu 02-VT)**: Ghi nhận số lô xuất, lý do xuất (bán hàng, chuyển kho, xuất quà tặng)[8].
    - **Biên bản kiểm kê kho (Mẫu 05-VT)**: Cho phép đối soát số liệu tồn sổ sách với tồn thực tế, tự động lập bút toán xử lý thừa/thiếu[20].

===> **Gợi ý triển khai kỹ thuật**:

- **Chứng từ điện tử**: Mọi chứng từ xuất/nhập kho, phiếu thu/chi, hóa đơn tạo ra từ phần mềm phải đáp ứng tính vẹn toàn dữ liệu và có chữ ký/nhận diện người lập theo quy định chứng từ điện tử tại Điều 17 Luật Kế toán[1].

C. #### Bộ chứng từ Kho Điện tử Chuẩn mực (Phụ lục I Thông tư 99/2025/TT-BTC)

Hệ thống phải tự động kết xuất các biểu mẫu chứng từ kho theo đúng quy định[5]:

* **Phiếu nhập kho (Mẫu 01-VT)**: Xác nhận số lượng thực nhập, mã lô, đơn giá và thành tiền[6]. Được lập khi mua hàng ngoài, hàng tự sản xuất, hoặc hàng thừa khi kiểm kê[7].

```
* **Phiếu xuất kho (Mẫu 02-VT)**: Ghi nhận số lượng thực xuất, lý do xuất (xuất bán, xuất chuyển kho nội bộ, xuất quà tặng khuyến mại)[1].

* **Biên bản tổng hợp kiểm kê (Mẫu 05-VT)**: Đối soát số liệu tồn sổ sách với số lượng thực tế kiểm kê[11][12]. Tự động phân loại hàng tốt 100%, hàng kém phẩm chất, hàng mất phẩm chất[11][12] và lập bút toán xử lý chênh lệch thừa/thiếu.
```

### Trích P5 — Tiêu chuẩn chứng từ điện tử

1. Gợi ý Triển khai Kỹ thuật & Bảo đảm Tính Hợp pháp (Technical Implementation)

a. Tiêu chuẩn Chứng từ Điện tử (Căn cứ Điều 17 Luật Kế toán)

Để dữ liệu xuất/nhập kho và hóa đơn từ phần mềm của bạn được cơ quan Thuế và Kiểm toán chấp nhận là chứng từ hợp lệ:

.Thể hiện đầy đủ nội dung chủ yếu: Mọi chứng từ điện tử khởi tạo phải chứa đủ thông tin: Tên/Số hiệu chứng từ, Ngày lập, Tên/Địa chỉ bên lập, Nội dung nghiệp vụ, Số lượng/Đơn giá/Thành tiền bằng số và bằng chữ, Chữ ký điện tử hoặc định danh người lập.

.Tính vẹn toàn và bảo mật dữ liệu (Data Integrity): Dữ liệu chứng từ điện tử phải được mã hóa, bảo đảm không bị thay đổi trong quá trình truyền nhận và lưu trữ.

.Giải pháp kỹ thuật: Sử dụng cơ chế mã hóa Hash SHA-256 / Digital Signature cho từng chứng từ. Khi một phiếu nhập/xuất đã duyệt, mọi thao tác sửa đổi trực tiếp vào Database sẽ làm sai lệch mã Hash và bị hệ thống cảnh báo vi phạm tính vẹn toàn.

### Trích E-Invoice — Lưu trữ XML/PDF gốc

- **Về phía Modular Document**: Lưu giữ toàn bộ file dữ liệu XML hóa đơn điện tử dạng nguyên bản. Áp dụng cơ chế mã hóa băm Hash (SHA-256) đảm bảo tính vẹn toàn, không bị can thiệp trái phép theo Điều 17 Luật Kế toán[7][8].
- **Về phía Modular Document**: Lưu giữ toàn bộ file dữ liệu XML gốc của hóa đơn điện tử. Mỗi hóa đơn sau khi ký số và nhận mã CQT sẽ được tính toán một chuỗi mã băm **Hash (SHA-256)** để khóa cứng dữ liệu, ngăn chặn mọi can thiệp trực tiếp vào cơ sở dữ liệu.

[DOC-01 — Quản trị mẫu](09%20%C2%B7%20Modular%20Document/DOC-01%20%E2%80%94%20Qu%E1%BA%A3n%20tr%E1%BB%8B%20m%E1%BA%ABu%20433185022afc81e985b7d7e3f2867b3c.md)

[DOC-02 — Lập hồ sơ từ source](09%20%C2%B7%20Modular%20Document/DOC-02%20%E2%80%94%20L%E1%BA%ADp%20h%E1%BB%93%20s%C6%A1%20t%E1%BB%AB%20source%20433185022afc81e88ff8dca19b4b255e.md)

[DOC-03 — Xác nhận, ký và phát hành](09%20%C2%B7%20Modular%20Document/DOC-03%20%E2%80%94%20X%C3%A1c%20nh%E1%BA%ADn,%20k%C3%BD%20v%C3%A0%20ph%C3%A1t%20h%C3%A0nh%20433185022afc81b1b674c74df4549f4d.md)

[DOC-04 — Tra cứu/tải/in và kiểm tra toàn vẹn](09%20%C2%B7%20Modular%20Document/DOC-04%20%E2%80%94%20Tra%20c%E1%BB%A9u%20t%E1%BA%A3i%20in%20v%C3%A0%20ki%E1%BB%83m%20tra%20to%C3%A0n%20v%E1%BA%B9n%20433185022afc818c86dbc26e43958056.md)

[DOC-05 — Điều chỉnh/thay thế](09%20%C2%B7%20Modular%20Document/DOC-05%20%E2%80%94%20%C4%90i%E1%BB%81u%20ch%E1%BB%89nh%20thay%20th%E1%BA%BF%20433185022afc81e5b55ac5342dc6f675.md)

[DOC-06 — Lưu trữ và đối soát](09%20%C2%B7%20Modular%20Document/DOC-06%20%E2%80%94%20L%C6%B0u%20tr%E1%BB%AF%20v%C3%A0%20%C4%91%E1%BB%91i%20so%C3%A1t%20433185022afc81a09e58d393d7fa6849.md)

[DOC-07 — Hồ sơ hóa đơn](09%20%C2%B7%20Modular%20Document/DOC-07%20%E2%80%94%20H%E1%BB%93%20s%C6%A1%20h%C3%B3a%20%C4%91%C6%A1n%20433185022afc81179660fd324018005e.md)