src/app/features (hoặc src/app/modules): Mỗi folder là một tính năng lớn.
Ví dụ: src/app/features/auth, src/app/features/dashboard.
Trong mỗi folder tính năng, tổ chức theo cấu trúc con:
components/: Chỉ chứa component thuộc tính năng đó.
services/: Service riêng cho tính năng.
models/: Interface riêng.
auth-routing.module.ts: Định tuyến riêng.
auth.module.ts: Module riêng (Lazy loading).
