# PosAdvance Product Onboarding V3 : Angular UX & Visual Design Report

> **Chủ đề:** Đặc tả trải nghiệm giao diện người dùng, Clean Architecture và Khả năng tiếp cận WCAG 2.2  
> **Frontend:** Angular 21 Standalone + PrimeNG 21 Aura + Tailwind CSS 4

---

## 1. NGUYÊN TẮC THIẾT KẾ & UI CLEAN ARCHITECTURE

### 1.1. Tuân thủ phân tách trách nhiệm (Separation of Concerns)
- **Component TS chỉ làm nhiệm vụ Orchestration:**
  - Component `ProductListPage` chỉ điều phối hiển thị, bắt sự kiện và gọi service.
  - Không hardcode mảng dữ liệu tĩnh, không viết inline logic tính toán tiền tệ phức tạp.
- **Tái sử dụng PrimeNG 21 Aura:**
  - Tuyệt đối không sinh bảng HTML trần (`<table>`, `<th>`, `<td>`).
  - Toàn bộ danh sách mẫu trong `TemplateLibraryModalComponent` sử dụng component chuẩn `<p-table>` của PrimeNG với:
    - Checkbox header và checkbox từng hàng (`p-tableHeaderCheckbox`, `p-tableCheckbox`).
    - Khả năng cuộn mượt mà `[scrollable]="true"` và `scrollHeight="420px"`.
    - Sắp xếp cột `pSortableColumn` kèm `<p-sortIcon>`.
    - Template rỗng chuẩn hóa `<ng-template pTemplate="emptymessage">`.
- **Zero Em-Dash Rule (`—`):**
  - Toàn bộ text giao diện, tiêu đề, mô tả và toast notifications cam kết không sử dụng ký tự em-dash (`—`), thay vào đó sử dụng dấu gạch ngang tiêu chuẩn (`-`) hoặc cấu trúc câu tự nhiên.

---

## 2. CHI TIẾT CÁC COMPONENT GIAO DIỆN

### 2.1. ProductOnboardingModalComponent (`app-product-onboarding-modal`)
- **Tiêu đề:** **Bắt đầu kinh doanh cùng PosAdvance**
- **Thông điệp:** "Thiết lập sản phẩm giúp bạn quản lý hàng hóa, tìm kiếm nhanh tại quầy, sử dụng giá bán phù hợp và theo dõi hoạt động kinh doanh dễ dàng hơn."
- **3 Khối Lợi ích trực quan:**
  1. *Sử dụng sản phẩm nhanh chóng:* Icon tia sét (Emerald) - Giải thích việc khởi tạo sản phẩm kèm giá chỉ trong 1 click.
  2. *Tùy chỉnh theo cửa hàng:* Icon thanh trượt (Amber) - Khả năng tùy chỉnh tên, hình ảnh, SKU và giá bán.
  3. *Quản lý tập trung:* Icon tòa nhà (Purple) - MerchantProduct dùng chung cho Merchant, các Store có thể cấu hình riêng.
- **Hành động rõ ràng:**
  - Nút chính nổi bật (Blue): `Dùng sản phẩm mẫu`.
  - Nút phụ (Grey): `Tự tạo sản phẩm`.
  - Nút bỏ qua (Muted text): `Bỏ qua, tôi sẽ thiết lập sau`.

### 2.2. TemplateLibraryModalComponent (`app-template-library-modal`)
- **Banner định hướng:** Hiển thị lưu ý *"Giá mẫu sẽ được sao chép thành giá riêng của bạn khi sử dụng sản phẩm này."*
- **Bộ lọc đa năng:**
  - Ô tìm kiếm tức thời theo tên hoặc mã mẫu sản phẩm.
  - Dropdown lọc theo Danh mục hàng hóa (Category).
  - Nút Refresh cập nhật danh sách với hiệu ứng xoay tròn trạng thái `pi-spin`.
- **Bảng dữ liệu PrimeNG:**
  - Hiển thị ảnh đại diện, tên mẫu, mã mẫu (dạng font mono chuyên nghiệp).
  - Hiển thị giá mẫu hệ thống định dạng tiền tệ VND (ví dụ: `29.000 VND`).
  - Huy hiệu cảnh báo màu cam cho mẫu thiếu giá: `Chưa có giá mẫu`.
  - Khi bật **"Tùy chỉnh trước khi tạo"**: Cột "Giá bán của bạn" xuất hiện với input number cho phép Merchant tự điền giá mong muốn.
- **Thanh tổng kết & CTA:**
  - Hiển thị số lượng mẫu đã chọn: `Đã chọn: N sản phẩm`.
  - Cảnh báo nếu có mẫu thiếu giá chưa được tùy chỉnh.
  - Nút bấm `Sử dụng N sản phẩm đã chọn` tự động khóa (disable) và hiển thị spinner khi đang gửi yêu cầu để bảo vệ submit lặp.

---

## 3. KHẢ NĂNG TIẾP CẬN (ACCESSIBILITY & WCAG 2.2)

- **Độ tương phản màu:** Toàn bộ text tuân thủ tỷ lệ tương phản tối thiểu 4.5:1 (Dark Slate/Cool Gray trên nền trắng hoặc light background).
- **Hỗ trợ bàn phím:** Dialog của PrimeNG hỗ trợ đóng bằng phím `Escape`, bẫy focus (focus trap) bên trong modal khi đang mở, các nút bấm có trạng thái `active:scale-95` phản hồi trực quan.
- **Responsive Viewports:** Tự động co giãn mượt mà trên Desktop (1440px), Laptop (1024px), Tablet (768px) và Mobile (375px).

