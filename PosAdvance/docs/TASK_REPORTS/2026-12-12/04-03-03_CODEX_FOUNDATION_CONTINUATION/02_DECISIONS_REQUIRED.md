# Decisions and dependencies

- Ghi nhận ba mã lựa chọn FINANCE, SALES và INVENTORY từ các nhu cầu được nêu trong đặc tả. Đây là contract cho màn hình lựa chọn nhu cầu hiện tại.
- FIN-01 và các UC bán hàng/kho yêu cầu dữ liệu và kiểm tra thuộc module vận hành. Các service Finance hiện khảo sát gồm cash shift, payment và ngân hàng. Chưa xác lập bằng chứng account/quỹ thu chi độc lập hoặc checkout/kho đã đủ điều kiện từ wizard. Readiness của chức năng đầu tiên cần nối từ module sở hữu trước cutover wizard.
- Xác minh seed và cấp quyền Group Owner trên môi trường đích. BusinessRoleQueryApiImpl.lockSystemGroupOwnerRole có kiểm tra Role hệ thống cấu hình. IdentityProvisioningService chỉ chấp nhận MERCHANT_OWNER/MERCHANT_STAFF trên event hiện tại. Tách xử lý IAM legacy khỏi quyền canonical Group.
- Route upgrade legacy vẫn tồn tại. Không tìm thấy caller frontend. Cần chính sách với Merchant Owner lịch sử trước khi gỡ route hoặc chuyển data. MEM-07 và AUTH-07 giữ SUPERSEDED.
