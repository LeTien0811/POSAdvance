# @pos-advance/shared

Thư viện nguồn (source library) dùng chung cho System Portal và Merchant Portal,
nạp qua tsconfig path `@pos-advance/shared`, không cần đóng gói riêng.

Chứa: cấu hình theme PrimeNG thống nhất, component trạng thái
loading/empty/error/blocked, chuẩn hóa phân trang và trích lỗi hiển thị.
Màu sắc/typography lấy từ global stylesheet của workspace
(`src/styles.css`, `src/styles/_variables.scss`), không định nghĩa bảng màu riêng.

Quy tắc: chỉ đưa vào đây thành phần thực sự dùng chung; không phụ thuộc
feature của Portal nào; component nghiệp vụ giữ tại Portal sở hữu.
Merchant Portal hiện giữ nguyên shared nội bộ tại `src/app/shared` để không
phá import hiện tại; việc chuyển dần từng thành phần sang thư viện này thực
hiện theo từng task có review, không sao chép hai implementation song song lâu dài.
