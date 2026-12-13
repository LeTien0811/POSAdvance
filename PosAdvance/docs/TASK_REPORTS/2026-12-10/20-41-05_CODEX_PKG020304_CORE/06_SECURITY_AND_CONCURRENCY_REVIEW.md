# Security and concurrency review

- JWT validation do Spring; live identity bằng Keycloak admin API, claim email phải khớp. Cần xác minh `keycloak.realm` là realm tương ứng issuer JWT, quyền service account, HTTP timeout, TLS, lỗi 404/503, email thay đổi và account bị khóa. Call live có thể diễn ra trong transaction đang giữ identity lock; cần đánh giá latency/deadlock và thiết kế preflight/recheck an toàn.
- Context request cache theo PKG-01; không có Group/working context mới; Role/permission và validity còn theo nguồn cũ. Không khẳng định chống rò hay tính mới nhất khi ghi.
- Organization branch Group chưa có; không tin groupId, merchantId hoặc storeId client làm evidence. Merchant–Store uniqueness ở DB và Merchant–Group status chưa xác minh.
- Phân quyền/Role delegation bị chặn cho create/copy vì policy chưa chốt; assignment writer cũ còn phải được rà soát. Không có Owner bypass mới.
- Chưa có transaction / lock thứ tự thống nhất cho working mới và role ownership. Race role/permission vs transaction, bulk phase, lost update, idempotency cần kiểm thử DB riêng. Không thay lock order hoặc tự khẳng định an toàn.
- Aspect dựa Spring proxy; self-invocation không được chặn. Cookie bearer + CSRF disabled, public endpoints, Redis fail-closed, trust proxy và Flyway auto-repair vẫn cần review.

## getMe
```mermaid
sequenceDiagram
    Client->>Membership: GET me
    Membership->>IAM: currentVerified
    IAM->>Keycloak: tìm account theo subject
    Keycloak-->>IAM: account + email status
    IAM-->>Membership: identity hoặc deny
    Membership->>Membership: membership / invitation / legacy context
    Membership-->>Client: session hoặc lỗi
```
## RequirePermission hiện tại
```mermaid
sequenceDiagram
    Client->>Spring: request với JWT
    Spring->>Aspect: method qua proxy
    Aspect->>Provider: current actor
    Aspect->>Authorization: author(action)
    Authorization-->>Aspect: decision
    Aspect->>Service: proceed nếu allow
```
## Setup Wizard hiện tại
```mermaid
sequenceDiagram
    Client->>Merchant: setup-wizard
    Merchant->>Membership: resolveVerifiedOwnerIdentity
    Membership->>Membership: requireSetupEligible / getMe live
    Merchant->>Membership: bootstrap assignment và role cũ
    Merchant->>Store: createInitialStore
    Note over Merchant,Store: transaction hiện có; WorkingContext mới chưa nối
```
## Group Upgrade — chưa triển khai đích
```mermaid
sequenceDiagram
    Client->>Membership: upgrade
    Membership->>Group: tạo Group (thiếu)
    Membership->>Merchant: liên kết (thiếu orchestration)
    Membership->>Authorization: chuyển ownership (thiếu)
    Note over Membership,Authorization: cần đồng bộ transaction và audit
```
## Role Maintenance
```mermaid
sequenceDiagram
    Client->>Authorization: thay permission role
    Authorization->>Authorization: kiểm actor / scope
    Authorization-->>Client: 409 copy required hoặc 503 policy chưa sẵn sàng
    Note over Authorization: Không tự chuyển nhân viên; retirement bị chặn
```
