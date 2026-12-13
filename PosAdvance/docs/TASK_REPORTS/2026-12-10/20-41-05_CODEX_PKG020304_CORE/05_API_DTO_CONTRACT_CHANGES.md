# API / DTO

- Internal `GroupQueryApi.findByIds(Collection<String>) -> List<GroupSummary>`: gọi batch, bỏ ID null/blank/trùng, chỉ trả Group tồn tại; không bảo đảm thứ tự và không thực hiện authorization. `GroupQueryApiImpl` duy nhất được tìm thấy phải implement; caller cần kiểm tra branch.
- `InvitationIdentityProvider.currentVerified`: giữ signature, thay behavior thành Keycloak live, 401 khi account không tồn tại/không enabled, 403 email chưa verified hoặc không khớp claim, 503 khi provider lỗi. Các Invitation caller, getMe và Setup Wizard chịu ảnh hưởng; mỗi lần gọi có thể thêm network call.
- `GET /api/v1/me` và session: shape DTO không đổi nhưng phụ thuộc Keycloak live; email phản hồi từ identity đã đối chiếu.
- MemberRole API: thao tác quản lý gán/thay/thu hồi trả 409 `MEMBER_MUST_BE_INACTIVE` nếu target ACTIVE; request gán cùng role hiện tại là no-op. Cần kiểm thử luồng PENDING/bootstrap.
- Role API: tạo/copy trả 503 `ROLE_DELEGATION_POLICY_UNAVAILABLE`; đổi tập permission của custom role trả 409 `ROLE_PERMISSION_COPY_REQUIRED`; ngừng Role trả 409 `ROLE_RETIREMENT_DEPENDENCIES_UNAVAILABLE`. `BusinessException` vẫn đóng gói code trong message, envelope status cũ. Đây là tạm chặn, UI cần hiển thị rõ.
- Không có thay đổi DTO/schema, seed hay migration. Client UI, Notification và Workflow cần regression, xem `evidence/callers.txt`.
