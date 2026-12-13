# POS Advance — Frontend Design System

Nguồn sự thật hiện tại trong repo: MerchantPosAdvanceUi/src/styles.css
(global), src/styles/{_variables.scss,_mixins.scss,app.scss}, PrimeNG theme
preset Aura + darkModeSelector '.dark' trong app.config.ts. Tên token cụ thể
phải lấy từ cấu hình thực tế này, không giả định token chưa tồn tại.

Bắt buộc: tái sử dụng màu/typography/spacing/border/radius/shadow/design token
đã cấu hình; không bảng màu riêng theo feature/module; không hard-code màu
trong component khi có token phù hợp; không HEX/RGB/HSL rải rác; không tự đổi
bảng màu thương hiệu/global theme. Token mới: kiểm tra token hiện có, ghi lý do,
điều phối qua một writer Design System duy nhất.
Màu semantic thống nhất: Primary, Secondary, Success, Warning, Error,
Information, Disabled, Background, Surface, Border, Text.

Stylesheet: ưu tiên global, CSS Variables, shared classes, theme tokens,
PrimeNG Theme API; component style chỉ cho layout/hành vi đặc thù. Không sao
chép khối CSS; hạn chế inline style, !important, ::ng-deep; không stylesheet
riêng trùng global token; không ghi đè global để sửa cục bộ.

Shared UI rà soát tái sử dụng: Button/Action, Input/Select/Search, Form Field/
Validation, Data Table, Pagination, Filter Panel, Dialog/Confirmation,
Status Badge, Empty/Loading/Skeleton/Error State, Page Header, Breadcrumb,
Permission-aware Action, Summary Card, Notification.

Nhất quán toàn Modular: màu, font, cỡ chữ, khoảng cách, radius, button
hierarchy, form/table/filter/dialog layout, icon, loading/empty/error/success,
responsive, dark/light nếu hỗ trợ. Giao diện POS/ERP rõ ràng chuyên nghiệp;
không mỗi trang một phong cách; không animation thừa hại hiệu năng/khả dụng;
đảm bảo contrast, keyboard navigation, focus state, accessibility.
AI Assistant dùng chung Design System này, không theme riêng; hiển thị rõ
citation, trạng thái xử lý và giới hạn câu trả lời AI.
