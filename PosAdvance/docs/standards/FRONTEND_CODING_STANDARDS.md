# POS Advance — Frontend Coding Standards (Angular/TypeScript)

Tuân thủ CODING_STANDARDS.md và FRONTEND_DESIGN_SYSTEM.md. Component-based,
nhất quán, tái sử dụng cao. Trước khi tạo UI mới kiểm tra Shared Components,
Core Services, Shared Directives/Pipes, Shared Interfaces/Models, Layout,
Form/Dialog/Table Components, Design System/global stylesheet.
Không tạo lại component tương đương. Component tái sử dụng thật giữa nhiều
feature → Shared theo cấu trúc repo; component một nghiệp vụ → feature sở hữu;
không đưa toàn bộ business component vào Shared; không wrapper máy móc mọi
PrimeNG component.

Component điều phối giao diện; API Service giao tiếp Backend; state theo kiến
trúc hiện tại. Không HTTP rải rác trong component khi đã có service; không sao
chép API client; không business rule phức tạp trong template; không suy diễn
authorization từ JWT role khi Backend có View/Action; ẩn button không thay
backend authorization; không mock API/DTO giả che Backend chưa xong; nhất quán
request/response/validation/error contract; UI phản ánh đúng trạng thái nghiệp vụ.
Tham chiếu hiện có: MerchantPosAdvanceUi/docs/ai/CODING_RULES.md,
docs/FINPOS-ui-clean-architecture.md (kiểm tra tính hiện hành khi áp dụng).
