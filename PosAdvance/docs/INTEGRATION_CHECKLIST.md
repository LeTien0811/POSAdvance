# Checklist tích hợp Merchant, Store, Membership và Authorization

Checklist chung cho quá trình tổ chức lại module. Chỉ đánh dấu hoàn thành sau khi đối chiếu source và developer xác minh tương ứng.

## Merchant và Store

- [ ] Chuyển caller Merchant cũ sang query/write API mới; đối chiếu kiểu trả về và trạng thái.
- [ ] Hoàn thiện kiểm tra quyền, Merchant đích và trạng thái trước khi cho phép sửa Merchant.
- [ ] Rà soát dữ liệu Merchant cũ, thống nhất status và quy tắc chuyển trạng thái trước khi ràng buộc schema.
- [ ] Chốt quy tắc trùng tên pháp lý và bảo vệ khi ghi đồng thời.
- [ ] Chốt ý nghĩa và điều kiện chuyển ACTIVE, INACTIVE, CLOSED của Store; kiểm tra giao dịch đang diễn ra.
- [ ] Đối chiếu create/update Store với các trường bắt buộc, kiểm tra scope, lock, version, audit và configuration.

## Membership và binding

- [ ] Chốt identity ID, merchant assignment ID, store assignment ID và ID dùng gán role.
- [ ] Chuyển tra cứu membership, assignment và Store được phân công ra Membership API.
- [ ] Chuyển các caller khỏi MembershipQueryApi.Legacy; giữ đúng trạng thái, phạm vi, version và lock.
- [ ] Hoàn thiện Merchant–Store binding: xác thực owner assignment từ Membership, Merchant/Store hợp lệ, trạng thái binding và chống tạo trùng.
- [ ] Kiểm tra thứ tự khóa và tránh vòng phụ thuộc giữa ba module.
- [ ] Rà soát Setup Wizard từ identity đã xác thực đến Merchant, owner assignment, Store, binding và role; đảm bảo rollback khi thất bại.

## Current Context và Authorization

- [ ] Xác thực JWT và email theo policy; không yêu cầu Merchant context trước bootstrap.
- [ ] Tạo context từ dữ liệu có thẩm quyền; kiểm tra identity, trạng thái, Merchant, Store và assignment.
- [ ] Tách role/permission theo context; giữ kiểm tra quyền ở backend cho từng thao tác.
- [ ] Thống nhất response views/actions cho UI; xử lý chuyển workspace và dữ liệu quyền cũ.
- [ ] Rà soát cô lập Merchant/Store, thu hồi quyền, cạnh tranh đồng thời, idempotency và audit.

## Kiểm chứng thủ công

- [ ] Developer biên dịch và khởi động ứng dụng; xử lý contract cũ còn chưa chuyển.
- [ ] Kiểm tra tạo mới, tìm kiếm, xem/sửa, quyền bị từ chối và dữ liệu khác Merchant/Store.
- [ ] Kiểm tra luồng mời, gán Store, gán role, thu hồi và thay đổi trạng thái.
- [ ] Ghi lại kết quả thực tế; không suy runtime thành công từ rà soát source.

## Foundation 12/12 — PKG-09–11

- [x] Rà tĩnh caller Setup Wizard, Group binding, Group session, capability selection và nguồn cấp quyền frontend. Không tìm thấy caller frontend cho /api/v1/groups/upgrade.
- [x] Cập nhật source để Setup Wizard nhận địa chỉ và điện thoại Store tùy chọn. V5_52 cần được kiểm chứng trên schema đích trước triển khai.
- [x] Bỏ Role JWT khỏi /api/v1/me và bỏ roleGuard frontend đã không còn caller. Workspace Start nhận Group context và chọn Merchant từ danh sách backend.
- [x] Lưu và audit lựa chọn nhu cầu cấp Group. Group API trả Action chỉnh lựa chọn theo quyền. Lựa chọn chưa xác nhận readiness hay kích hoạt nghiệp vụ.
- [ ] Nối Group-first bootstrap với readiness thực của chức năng đầu tiên, Group Owner role seed, retry có chứng cứ và xử lý legacy. Wizard hiện vẫn dùng bootstrap Merchant Owner.
- [ ] Kiểm tra readiness theo scope, revalidation khi command, nghĩa vụ khi tắt, history và residual operations. Chưa có cutover authority cho các module kinh doanh.
- [ ] Mở rộng View/Action trên Overview và chuyển caller từ snapshot raw Permission trong AuthorizationFacade. Giữ kiểm tra quyền API.
- [ ] Build, test, migration và runtime. Trạng thái NOT RUN.

## Foundation CP-02 — source evidence

- [x] Endpoint Group-first staged, canonical Group Owner và history, binding theo bằng chứng cùng transaction và biên nhận retry. Chưa có adapter readiness thật, chưa chuyển Wizard frontend.
- [x] Contract module sở hữu readiness và nghĩa vụ. Group khóa, cấu hình và ghi audit. Workspace và Overview có projection View/Action.
- [x] V5_53 yêu cầu rõ canonical Store trước ALTER. Fresh Flyway có thể thiếu baseline Store từ V5_42. Migration cũ giữ nguyên.
- [ ] Seed/cấu hình Group Owner xác minh trên target. Nối FIN-01 hoặc capability thực đủ điều kiện, giữ lock Group trong command module. Chuyển các caller legacy còn lại sau khi contract tương ứng sẵn sàng.
- [ ] Build, test, application, migration, SQL và provider đều NOT RUN. Xem [CP-02](TASK_REPORTS/2026-12-12/04-03-03_CODEX_FOUNDATION_CONTINUATION/07_CP_02_GROUP_FIRST_CAPABILITY_VIEWS.md).
