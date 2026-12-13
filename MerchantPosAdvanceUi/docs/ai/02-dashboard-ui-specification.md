# 🌊 FINPOS DASHBOARD UI SPECIFICATION - V2.0 (DATA-FIRST & RESTRAINED DESIGN)

> **Sản phẩm:** FINPOS (Financial POS System) | **Nền tảng / Dự án:** FINADVANCE (POS Advance Fintech Platform)  
> **Phiên bản:** Enterprise Dashboard MVP (V2.0 — Data-First & Restrained Elegance)  
> **Công nghệ:** Angular 21 + PrimeNG 21 + Tailwind CSS 4 + SCSS  
> **Mục tiêu:** Giao diện tài chính chuyên nghiệp, tối giản, tiết chế, lấy dữ liệu bảng biểu làm trọng tâm, tuân thủ nghiêm ngặt tiêu chuẩn WCAG 2.2 AAA/AA và hỗ trợ tối ưu người dùng mọi lứa tuổi.

---

## 1. NGUYÊN TẮC THIẾT KẾ CỐT LÕI (DESIGN PRINCIPLES)

1. **Triệt để loại bỏ cảm giác "AI-Generated" (Anti-AI-Generated Look):**
   - **CẤM:** Không sử dụng badge, pill, hoặc nhãn in hoa (`text-[10px] uppercase tracking-wider`) để trang trí tiêu đề hoặc tạo điểm nhấn giả tạo.
   - **CẤM:** Không dùng `stat-pill` lồng huy hiệu, không đặt badge `FINPOS V1.0` hay `Nền tảng giải pháp` cạnh tiêu đề chính. Tiêu đề nổi bật tự nhiên nhờ cỡ chữ, độ đậm vừa đủ và khoảng trắng.
   - **CẤM:** Không biến mọi nội dung thành card riêng biệt với viền dày và shadow đậm. Không bọc mỗi con số hay mỗi icon vào một thẻ bóng bẩy.
   - **CHUẨN:** Bề mặt phẳng tinh tế, đường phân cách mảnh 1px (`#E3E7E2`), đổ bóng cực nhẹ (`shadow-xs` / `0 1px 2px rgba(0,0,0,0.04)`), khoảng trắng thoáng đãng.
2. **Data-First — Dữ liệu là trọng tâm:**
   - Đối với các màn hình quản lý danh mục (sản phẩm, kho, điểm bán, nhân sự, đơn hàng, giao dịch), bố cục ưu tiên tuyệt đối theo thứ tự:
     1. Tiêu đề màn hình ngắn gọn kèm mô tả súc tích và nút hành động chính.
     2. Dải tóm tắt chỉ số nhẹ nhàng dạng hàng chữ phẳng (Inline Metrics Strip), không dùng card khối cồng kềnh.
     3. Thanh công cụ tìm kiếm và lọc trạng thái.
     4. Bảng dữ liệu chính (`p-table`) chiếm diện tích tối ưu, rõ ràng, căn lề chuẩn mực.
     5. Phân trang backend và thông tin tổng số bản ghi.
3. **Tối ưu thanh cuộn & Không lồng Scrollbar:**
   - Trang sử dụng luồng cuộn dọc tự nhiên của layout chính. CẤM đặt `overflow-y-auto` máy móc lên từng container con gây ra 2-3 thanh cuộn dọc lồng nhau.
   - Bảng dữ liệu sử dụng `[scrollable]="true"` và chỉ cho phép cuộn ngang cục bộ trong vùng bảng khi màn hình hẹp hơn các cột dữ liệu. Cấm thanh cuộn ngang toàn trang.
4. **Cấm dấu Em-dash (Zero Em-dashes):** Tuyệt đối không dùng dấu gạch ngang dài (`—`) trong template, nhãn UI hoặc toast. Dùng dấu hai chấm (`:`), dấu gạch nối ngắn (`-`), hoặc ngoặc đơn.
5. **Tiêu chuẩn WCAG 2.2 AA/AAA:**
   - Văn bản chính (`#242A26`) trên nền trắng đạt **14.8:1** (vượt xa chuẩn AAA 7:1).
   - Văn bản phụ (`#606B63`) đạt **5.5:1** (đạt chuẩn AA $\ge 4.5:1$).
   - Nút bấm và vùng chạm (touch target) tối thiểu 48px đến 52px.

---

## 2. BẢNG MÀU CHUẨN & TYPOGRAPHY (DESIGN TOKENS SSOT)

Toàn bộ CSS Variables được định nghĩa tại `src/styles/_variables.scss` và ánh xạ đồng bộ qua `@theme` trong `src/styles.css`:

### 2.1. Color Tokens

| Nhóm màu | Biến CSS | Mã Hex | Tương phản trên Trắng | Mục đích sử dụng |
|---|---|---|---|---|
| **Primary (Sage Forest)** | `--color-primary-0` | `#EAF1EC` | - | Nền highlight nhẹ, badge active trạng thái |
| | `--color-primary-50` | `#D6E4DB` | - | Đường viền tương tác nhạt |
| | `--color-primary-100` | `#88A794` | - | Icon phụ, đường kẻ phân cách nhẹ |
| | `--color-primary-200` | `#5C846E` | 3.5:1 | Hover trên nút phụ, tiêu đề phụ |
| | `--color-primary-300` | `#456A56` | **6.1:1** (AA) | **Brand Primary**: Nút CTA chính, Sidebar link active |
| | `--color-primary-400` | `#365644` | **8.2:1** (AAA) | Hover của nút chính |
| | `--color-primary-500` | `#233B2E` | **12.5:1** (AAA) | Điểm nhấn tối nhất của thương hiệu |
| **Secondary (Deep Teal)** | `--color-secondary-0` | `#E6F4F2` | - | Nền tài chính, badge tiền vào |
| | `--color-secondary-100` | `#14B8A6` | - | Điểm nhấn tăng trưởng đồ thị |
| | `--color-secondary-200` | `#0F766E` | **5.5:1** (AA) | Nút phụ, liên kết đối soát |
| | `--color-secondary-300` | `#115E59` | **7.1:1** (AAA) | Text teal tương phản cao |
| **Neutral & Surface (Restrained)** | `--color-greyScale-0` | `#FFFFFF` | 1:1 | **Surface**: Nền Card, Modal, Dropdown |
| | `--color-greyScale-25` | `#F7F8F6` | 1.05:1 | **Canvas**: Nền tổng thể toàn trang |
| | `--color-greyScale-50` | `#F1F3F0` | 1.15:1 | **Surface subtle**: Nền hàng bảng hover, ô tìm kiếm |
| | `--color-greyScale-100` | `#E3E7E2` | 1.30:1 | **Border**: Viền ngăn cách nhẹ, divider |
| | `--color-greyScale-200` | `#CBD2CA` | 1.63:1 | Viền Card phụ khi hover, viền input |
| | `--color-greyScale-300` | `#9DA79E` | 2.56:1 | Icon inactive, trạng thái disabled |
| | `--color-greyScale-400` | `#657067` | **4.6:1** (AA) | **Text muted**: Timestamp, metadata cần hiển thị |
| | `--color-greyScale-500` | `#606B63` | **5.5:1** (AA) | **Text secondary**: Mô tả, thông tin phụ |
| | `--color-greyScale-600` | `#444C46` | **8.5:1** (AAA) | Body text, nội dung bảng biểu |
| | `--color-greyScale-700` | `#333A35` | **11.2:1** (AAA) | Tiêu đề phụ H2/H3 |
| | `--color-greyScale-800` | `#242A26` | **14.8:1** (AAA) | **Text primary**: Tiêu đề chính H1, số tiền nổi bật |
| | `--color-greyScale-900` | `#171B18` | **18.2:1** (AAA) | Điểm nhấn tương phản sâu nhất |
| **Alert Semantic** | `--color-alertSuccess-200` | `#15803D` | **5.02:1** (AA) | Giao dịch thành công, số dương |
| | `--color-alertWarning-200` | `#B45309` | **5.02:1** (AA) | Cảnh báo đối soát, tạm ngưng |
| | `--color-alertError-200` | `#B91C1C` | **6.47:1** (AA) | Lỗi hệ thống, giao dịch thất bại |
| | `--color-alertInfo-200` | `#1D4ED8` | **6.55:1** (AA) | Thông tin chỉ dẫn |

### 2.2. Typography System
- **Font-sans (Toàn bộ giao diện, form, bảng số liệu):** `'Inter', -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif`.
- **Tỉ lệ font chuẩn:**
  - `--text-h1`: `2rem` (32px) - Font weight 700 - Line height 1.25
  - `--text-h2`: `1.5rem` (24px) - Font weight 600 - Line height 1.3
  - `--text-h3`: `1.25rem` (20px) - Font weight 600 - Line height 1.4
  - `--text-body`: `1rem` (16px) - Font weight 400 - Line height 1.5
  - `--text-small`: `0.875rem` (14px) - Font weight 400 - Line height 1.5
  - `--text-xs`: `0.75rem` (12px) - Font weight 500 - Line height 1
- **Hiển thị số tiền & mã định danh:**
  - Áp dụng class `font-mono tabular-nums` để các con số thẳng hàng khi so sánh trong bảng biểu.

---

## 3. KIẾN TRÚC BẢNG PRIMENG VÀ PHÂN TRANG BACKEND (PAGINATION ARCHITECTURE)

### 3.1. Nguyên tắc Phân trang từ Backend
1. **Tuyệt đối cấm phân trang giả lập bằng `slice()` ở Frontend:**
   - Không tải toàn bộ dữ liệu danh sách lớn về client rồi dùng hàm cắt mảng `slice()` để phân trang.
   - Mọi thao tác đổi trang (`first`), đổi số dòng (`rows`), sắp xếp (`sortField`, `sortOrder`), và tìm kiếm/lọc bắt buộc gửi tham số xuống Backend API.
2. **Cấu trúc DTO dùng chung chuẩn hóa:**
   - `PageQuery` (`src/app/core/models/pagination.model.ts`): Chứa `page`, `size`, `sortField`, `sortOrder`, `search`, `filters`.
   - `PageResult<T>`: Chứa `items: T[]`, `totalElements: number`, `page: number`, `size: number`, `totalPages: number`.
3. **Cầu nối Adapter dùng chung (`PrimeTableAdapter`):**
   - Vị trí: `src/app/shared/utils/prime-table.adapter.ts`.
   - Chuyển sự kiện `TableLazyLoadEvent` từ PrimeNG `<p-table (onLazyLoad)="...">` thành `PageQuery`.
   - Chuyển `PageQuery` thành HTTP query params cho `ApiService.get(url, params)`.
   - Chuẩn hóa response từ Spring Data `Page<T>` thành `PageResult<T>`.

### 3.2. Mẫu triển khai Component chuẩn (Template Pattern)
```html
<p-table
  [value]="items()"
  [lazy]="true"
  (onLazyLoad)="onLazyLoad($event)"
  [paginator]="true"
  [rows]="pageSize()"
  [totalRecords]="totalRecords()"
  [rowsPerPageOptions]="[10, 20, 50]"
  [loading]="isLoading()"
  [rowHover]="true"
  [scrollable]="true"
  [tableStyle]="{ 'min-width': '60rem' }"
  styleClass="p-datatable-sm w-full bg-white text-greyScale-800"
>
  <ng-template pTemplate="header">
    <tr class="bg-greyScale-25 border-b border-greyScale-100 text-xs text-greyScale-600 font-semibold uppercase tracking-wider">
      <th pSortableColumn="code" class="p-3.5 text-left">Mã <p-sortIcon field="code" /></th>
      <th pSortableColumn="name" class="p-3.5 text-left">Tên <p-sortIcon field="name" /></th>
      <th pSortableColumn="status" class="p-3.5 text-center">Trạng thái <p-sortIcon field="status" /></th>
    </tr>
  </ng-template>
  <ng-template pTemplate="body" let-row>
    <tr class="border-b border-greyScale-100 hover:bg-greyScale-25 transition-colors text-sm">
      <td class="p-3.5 font-mono text-xs">{{ row.code }}</td>
      <td class="p-3.5">{{ row.name }}</td>
      <td class="p-3.5 text-center">{{ row.status }}</td>
    </tr>
  </ng-template>
  <ng-template pTemplate="empty">
    <tr>
      <td colspan="3" class="p-8 text-center text-greyScale-500">
        Không tìm thấy bản ghi phù hợp.
      </td>
    </tr>
  </ng-template>
</p-table>
```

---

## 4. XỬ LÝ LỖI & TOÀN VẸN SỐ LIỆU TÀI CHÍNH

1. **Không nuốt lỗi & Không fallback về 0:**
   - Khi API phân trang hoặc lấy số dư trả về lỗi: hiển thị Error State nội dòng với nút "Thử lại", ghi log chẩn đoán an toàn qua `NGXLogger`.
   - CẤM tự ý gán số tiền lỗi bằng 0 hoặc dùng `.filter()` âm thầm loại bỏ giao dịch hỏng.
2. **Chống Race Condition trong tìm kiếm:**
   - Sử dụng RxJS `switchMap` hoặc lưu trữ `lastLazyEvent` kết hợp `takeUntilDestroyed` để request cũ bị chậm không ghi đè kết quả truy vấn mới.
