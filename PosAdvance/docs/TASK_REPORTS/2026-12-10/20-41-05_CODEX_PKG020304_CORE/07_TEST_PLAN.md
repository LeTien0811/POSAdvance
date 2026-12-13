# Test plan — NOT RUN

Không build, test, runtime, provider hay DB. Chưa thêm test source; các constructor test cũ cần rà soát khi được phép.

- Identity: valid JWT + live account, not found, disabled, verified false, email đổi, Keycloak timeout/5xx, issuer/realm mismatch; confirm getMe/setup/invitation fail closed và không ghi dở.
- Member–Role: đổi và thu hồi với Member ACTIVE bị từ chối, INACTIVE được kiểm tra; lặp cùng Role không ghi thêm; kiểm tra bootstrap/invitation riêng.
- Role: cùng permission chỉ đổi metadata; khác permission 409; initial copy và create 503 khi policy chưa chốt; không chuyển Member; retirement 409 khi dependency chưa có; no privilege escalation.
- Group query: empty/null, duplicate/blank, missing ID, batch query và caller branch; không suy quyền từ ID.
- Membership: nhiều WORKING/PENDING, actor INACTIVE, term chưa đến/expired/thiếu timezone, self history và lịch sử tenant cũ; lock, optimistic version, rollback history.
- Organization: Merchant B không quản lý Store A1; concurrent ACTIVE bindings; Group upgrade và role ownership rollback; consent.
- Tích hợp: two users request cache, AOP self-invocation, concurrent role change/permission revoke, database race và migration staging, frontend 401/403/409/503.

Khi Owner cho phép: dùng guarded test runner theo `.agents/rules/FINPOS-coding-standards.md`, audit manifest/selector trước chạy; không đề xuất chạy raw Maven hay DB thật. Thử HTTP/Keycloak chỉ với sandbox và phê duyệt tương ứng.
