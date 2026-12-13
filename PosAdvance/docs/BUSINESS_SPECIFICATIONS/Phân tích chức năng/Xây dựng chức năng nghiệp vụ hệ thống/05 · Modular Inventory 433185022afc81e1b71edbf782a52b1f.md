# 05 · Modular Inventory

<aside>
📌

**ĐẶC TẢ NGHIỆP VỤ ĐÍCH — REVIEW REQUIRED**

Thiết kế theo quyết định Owner và phạm vi ủy quyền TL-03, 12/12/2026. SOURCE: REVIEW_REQUIRED; VERIFY: NOT_RUN. Contract logic, không xác lập schema vật lý. Tư liệu nghiên cứu giữ nguyên để truy vết.

</aside>

## 1. Mục tiêu

Inventory là nguồn sự thật về số lượng, giá trị tồn, lot, reservation và movement của Store; không tự sở hữu phiếu kho hoặc Order.

## 2. Business Rules

- INV-BR-01: UNTRACKED không tạo balance/movement giả; QUANTITY_TRACKED theo lượng; LOT_TRACKED theo lot. Tracking tuân Product/Group và chuẩn hệ thống; Store chỉ dữ liệu/readiness. Dịch vụ không tồn. Chặn tracked khi chưa setup, không fallback.
- INV-BR-02: onHand và reserved tách biệt; available = onHand − reserved (theo điều kiện lot có thể bán). Không âm mặc định; không dùng tồn hỏng/hết hạn như tồn bán. Kiểm tra và khóa nhất quán khi reserve/commit/release.
- INV-BR-03: movement append-only có source/line/event/idempotency, qty cơ sở, unit/factor snapshot, cost evidence, occurredAt/postedAt, store. Balance là projection nhất quán; không sửa trực tiếp. Đối soát đầu + nhập − xuất ± điều chỉnh = cuối.
- INV-BR-04: lot giữ nguồn nhập, quy cách, lượng, cost gốc, MFG/EXP nếu áp dụng; không sửa hệ số đã dùng. FEFO/FIFO vật lý khác valuation. Ưu tiên FEFO nếu có hạn, tie deterministic; không bán lô hết hạn; thủ công chọn lot chỉ đúng quyền/chứng cứ.
- INV-BR-05: mặc định tái sử dụng bình quân di động nếu source xác nhận; hỗ trợ đích danh/FIFO/bình quân cuối kỳ chỉ khi chế độ kế toán và setup cho phép. Không gán tất cả phương pháp là bắt buộc pháp luật. Chọn nhất quán phạm vi/kỳ, đổi phương pháp có phê duyệt/đối soát; không tính lại lịch sử đã khóa. Bình quân cuối kỳ có provisional/final evidence và điều chỉnh hợp lệ, không giả đã final.
- INV-BR-06: xuất/return giữ allocation và cost gốc; trả theo lượng còn được trả, không lấy giá vốn master hiện tại. Chuyển kho bảo toàn giá trị theo policy; chênh lệch rounding có bằng chứng. Decimal/BigDecimal, precision theo source và yêu cầu chứng từ; không float.
- INV-BR-07: reserve cho đơn chưa giao nếu cần; POS giao ngay có thể commit trực tiếp nguyên tử. Release khi cancel/expiry hợp lệ, không release đã xuất; paid/unknown phải đối soát trước hủy. Không giữ reservation vô hạn. Không tự commit độc lập khi Order/Stock rollback.
- INV-BR-08: kiểm tra scope, kỳ, readiness, voucher lock và concurrency; idempotency cùng key/same payload, khác payload conflict. Không gọi provider trong lock. Ngừng kho giữ lịch sử, chặn nếu còn reservation/obligation.

## 3. Dữ liệu logic

Balance (store/product/baseQty/reserved/value/version); Lot (store/product/sourceLine/qty/remaining/unitFactor/cost/expiry/purpose); Movement (source, direction, baseQty, cost, lot allocation, effective time); Reservation (source/line, quantity/lot, expiry/status/version); ValuationPolicy/evidence. Không bắt tạo tất cả bảng; reuse hiện có. Stock/Order gọi Inventory API; Inventory không phụ thuộc nội bộ Order. Accounting đọc bằng chứng giá vốn; Reporting read-only.

## 4. Danh sách Use Case

7 trang chi tiết hiện hành; Business Rules và ownership chung ở trang Modular. Contract kỹ thuật cần khảo sát, VERIFY: NOT_RUN.

| Mã | Use Case |
| --- | --- |
| IVT-01 | [IVT-01 — Kiểm tra tồn và allocate](05%20%C2%B7%20Modular%20Inventory/IVT-01%20%E2%80%94%20Ki%E1%BB%83m%20tra%20t%E1%BB%93n%20v%C3%A0%20allocate%20433185022afc8142a73ad3c761e215d6.md) |
| IVT-02 | [IVT-02 — Reserve và release](05%20%C2%B7%20Modular%20Inventory/IVT-02%20%E2%80%94%20Reserve%20v%C3%A0%20release%20433185022afc81f29382ef09235cf885.md) |
| IVT-03 | [IVT-03 — Nhập và valuation](05%20%C2%B7%20Modular%20Inventory/IVT-03%20%E2%80%94%20Nh%E1%BA%ADp%20v%C3%A0%20valuation%20433185022afc8140833ad5f781aacb81.md) |
| IVT-04 | [IVT-04 — Xuất và giá vốn](05%20%C2%B7%20Modular%20Inventory/IVT-04%20%E2%80%94%20Xu%E1%BA%A5t%20v%C3%A0%20gi%C3%A1%20v%E1%BB%91n%20433185022afc81e58893c3cfa0b79cea.md) |
| IVT-05 | [IVT-05 — Hoàn trả/chuyển kho/điều chỉnh](05%20%C2%B7%20Modular%20Inventory/IVT-05%20%E2%80%94%20Ho%C3%A0n%20tr%E1%BA%A3%20chuy%E1%BB%83n%20kho%20%C4%91i%E1%BB%81u%20ch%E1%BB%89nh%20433185022afc8141b08becc6b948d763.md) |
| IVT-06 | [IVT-06 — Đối soát, closing và báo cáo](05%20%C2%B7%20Modular%20Inventory/IVT-06%20%E2%80%94%20%C4%90%E1%BB%91i%20so%C3%A1t,%20closing%20v%C3%A0%20b%C3%A1o%20c%C3%A1o%20433185022afc81869efef15c0ca19b76.md) |
| IVT-07 | [IVT-07 — Cận hạn và quản trị lot](05%20%C2%B7%20Modular%20Inventory/IVT-07%20%E2%80%94%20C%E1%BA%ADn%20h%E1%BA%A1n%20v%C3%A0%20qu%E1%BA%A3n%20tr%E1%BB%8B%20lot%20433185022afc81c6b106f38dbd971207.md) |

## 5. Nguồn và giới hạn

TL-03 LOT và đơn vị cơ sở; tư liệu Owner về FIFO/FEFO/WAC/đích danh, sổ kho cần xác minh chế độ. Phương án mặc định WAC là thiết kế ủy quyền có điều kiện source audit. Không xác nhận thuật toán hiện hữu, schema, test đã chạy.

## Tư liệu nghiên cứu thuế — chuyển từ trang tổng quan

<aside>
📚

**TƯ LIỆU NGUỒN — CHƯA KIỂM CHỨNG PHÁP LÝ / CHƯA PHÊ DUYỆT IMPLEMENTATION**

Nguồn: mục “Các vấn đề về thuế mà tôi đã tìm hiểu” trong [Xây dựng chức năng nghiệp vụ hệ thống](../X%C3%A2y%20d%E1%BB%B1ng%20ch%E1%BB%A9c%20n%C4%83ng%20nghi%E1%BB%87p%20v%E1%BB%A5%20h%E1%BB%87%20th%E1%BB%91ng%20433185022afc808cbae9e177722c3778.md), ngày 11/12/2026. Đây là bản sao nội dung nghiên cứu, không phải Business Rules đã duyệt. Các ký hiệu [1], [2]... được giữ từ nguồn; trang gốc chưa kèm danh mục tài liệu đối chiếu đầy đủ.

Giữ toàn văn P4 và đoạn liên quan từ P1/P5. Các phương pháp giá vốn là hướng nghiên cứu, chưa quyết định triển khai đồng thời tất cả. Phân biệt FEFO/FIFO picking và valuation; định hướng WAC hiện có không bị thay đổi.

</aside>

### P4 — Inventory & Batch Management (toàn văn)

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

### Trích P1 — Quy đổi DVT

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

### Trích P5 — Sổ chi tiết kho và nhập–xuất–tồn

c. Sổ chi tiết Kho & Bảng tổng hợp Nhập - Xuất - Tồn

- **Bảng tổng hợp Nhập - Xuất - Tồn kho (Mẫu S04b8-DN / S11-DN)**: Phản ánh chi tiết theo từng SKU: *Số dư đầu kỳ + Phát sinh Nhập trong kỳ - Phát sinh Xuất trong kỳ = Số dư cuối kỳ* (cả về số lượng và giá trị tiền)[16][17].
- **Sổ chi tiết vật liệu, sản phẩm, hàng hóa (Mẫu S10-DN)** & **Thẻ kho (Mẫu S12-DN / Mẫu S02-BH)**: Phản ánh biến động tăng/giảm chi tiết theo từng lần phát sinh chứng từ nhập xuất kho[18][19].

[IVT-01 — Kiểm tra tồn và allocate](05%20%C2%B7%20Modular%20Inventory/IVT-01%20%E2%80%94%20Ki%E1%BB%83m%20tra%20t%E1%BB%93n%20v%C3%A0%20allocate%20433185022afc8142a73ad3c761e215d6.md)

[IVT-02 — Reserve và release](05%20%C2%B7%20Modular%20Inventory/IVT-02%20%E2%80%94%20Reserve%20v%C3%A0%20release%20433185022afc81f29382ef09235cf885.md)

[IVT-03 — Nhập và valuation](05%20%C2%B7%20Modular%20Inventory/IVT-03%20%E2%80%94%20Nh%E1%BA%ADp%20v%C3%A0%20valuation%20433185022afc8140833ad5f781aacb81.md)

[IVT-04 — Xuất và giá vốn](05%20%C2%B7%20Modular%20Inventory/IVT-04%20%E2%80%94%20Xu%E1%BA%A5t%20v%C3%A0%20gi%C3%A1%20v%E1%BB%91n%20433185022afc81e58893c3cfa0b79cea.md)

[IVT-05 — Hoàn trả/chuyển kho/điều chỉnh](05%20%C2%B7%20Modular%20Inventory/IVT-05%20%E2%80%94%20Ho%C3%A0n%20tr%E1%BA%A3%20chuy%E1%BB%83n%20kho%20%C4%91i%E1%BB%81u%20ch%E1%BB%89nh%20433185022afc8141b08becc6b948d763.md)

[IVT-06 — Đối soát, closing và báo cáo](05%20%C2%B7%20Modular%20Inventory/IVT-06%20%E2%80%94%20%C4%90%E1%BB%91i%20so%C3%A1t,%20closing%20v%C3%A0%20b%C3%A1o%20c%C3%A1o%20433185022afc81869efef15c0ca19b76.md)

[IVT-07 — Cận hạn và quản trị lot](05%20%C2%B7%20Modular%20Inventory/IVT-07%20%E2%80%94%20C%E1%BA%ADn%20h%E1%BA%A1n%20v%C3%A0%20qu%E1%BA%A3n%20tr%E1%BB%8B%20lot%20433185022afc81c6b106f38dbd971207.md)