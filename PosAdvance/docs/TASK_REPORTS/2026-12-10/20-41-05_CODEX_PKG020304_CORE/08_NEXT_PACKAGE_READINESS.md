# Readiness — BLOCKED

Invitation hiện gọi `InvitationIdentityProvider.currentVerified`, nhưng contract live cần test provider; lifecycle còn dựa assignment cũ. Renewal/Scheduler chưa có MemberWorkingContext chuẩn hoặc API revalidation/locking. Workflow cần trusted execution actor, branch và evidence mới. Notification chưa được thay đổi.

Ưu tiên: (1) chốt delegation và kiểm kê dữ liệu; (2) Organization branch/binding và owner role; (3) MemberWorkingContext + history + migration/lock, làm nguồn duy nhất; (4) Role pool/immutable copy, RequirePermission + revalidation; (5) setup/group upgrade; (6) compatibility và focused verification. Không gọi package tiếp theo đã sẵn sàng cho production.
