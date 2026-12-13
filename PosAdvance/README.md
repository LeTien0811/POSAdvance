# Đồ Án Tốt Nghiệp: Financial OS

**Tên đề tài:** Giải pháp chuyển đổi số bán hàng và tự động hóa tổng hợp dữ liệu hỗ trợ khai báo thuế dành cho doanh nghiệp vừa và nhỏ.

Đây là kho lưu trữ mã nguồn và tài liệu của dự án Đồ án tốt nghiệp. Hệ thống cung cấp giải pháp quản trị bán hàng toàn diện, tập trung vào việc số hóa các nghiệp vụ kinh doanh và tự động hóa quy trình tổng hợp dữ liệu để phục vụ công tác khai báo thuế.

## 1. Kiến trúc hệ thống

Dự án được xây dựng trên nền tảng kiến trúc **Microservices** để đảm bảo khả năng mở rộng, tính linh hoạt và độc lập giữa các module. Các công nghệ và mô hình kiến trúc cốt lõi bao gồm:

- **Mô hình BFF (Backend for Frontend):** Tối ưu hóa API trả về cho từng nền tảng người dùng.
- **Microservices với Spring Boot:** Mỗi dịch vụ đóng vai trò xử lý một nghiệp vụ cụ thể.
- **Bảo mật và Định danh (IAM):** Tích hợp SSO với Keycloak để quản lý xác thực tập trung.
- **Quản lý quy trình nghiệp vụ (BPM):** Sử dụng Camunda BPM để chuẩn hóa và tự động hóa các quy trình (vd: đăng ký thanh toán, tổng hợp dữ liệu thuế).
- **Frontend:** Phát triển giao diện người dùng bằng Angular.
- **Triển khai (Deployment):** Đóng gói và vận hành thông qua hệ sinh thái Docker.

## 2. Cấu trúc các phân hệ

Hệ thống được chia thành các dịch vụ độc lập sau:

- **[CatalogService](./CatalogService):** Quản lý danh mục sản phẩm, hàng hóa và dữ liệu kho hàng.
- **[DashboardService](./DashboardService):** Cung cấp API phục vụ thống kê, báo cáo và dữ liệu biểu đồ tổng quan.
- **[EurekaServer](./EurekaServer):** Service Registry trung tâm, đảm nhiệm việc đăng ký và quản lý các microservices.
- **[FinanceService](./FinanceService):** Xử lý các nghiệp vụ tài chính, thanh toán và quản lý nguồn tiền.
- **[fintech_docker](./fintech_docker):** Chứa các cấu hình Docker Compose và Dockerfile phục vụ môi trường triển khai toàn hệ thống.
- **[GateWayFintech](./GateWayFintech):** API Gateway đảm nhận việc định tuyến request, xử lý bảo mật đầu vào và kiểm soát lưu lượng.
- **[MerchantService](./MerchantService):** Quản lý thông tin đối tác (Merchant), cửa hàng và cấu trúc nhân sự (Staff/User).
- **[OrderService](./OrderService):** Quản lý toàn trình vòng đời đơn hàng, từ khi khởi tạo đến khi hoàn tất giao dịch.
- **[TaxOSCamunda](./TaxOSCamunda):** Tích hợp Camunda BPM để thiết kế và quản lý các luồng quy trình tổng hợp dữ liệu tự động phục vụ kê khai thuế.

## 3. Tài liệu Dự án

- **[TaiLieu](./TaiLieu):** Thư mục lưu trữ toàn bộ tài liệu nghiên cứu và thiết kế của đồ án, bao gồm:
  - Đặc tả yêu cầu phần mềm và phân tích luồng chức năng.
  - Sơ đồ kiến trúc tổng thể, sơ đồ cơ sở dữ liệu.
  - Các nghiên cứu về cơ chế phân tán, cơ chế xác thực và Rate Limit.
  - Biên bản công việc và đánh giá hiệu năng hệ thống.

## 4. Môi trường Phát triển

- Cấu hình IDE được thiết lập sẵn trong thư mục **[.vscode](./.vscode)**.
- Hệ thống hỗ trợ khởi chạy nhanh thông qua hạ tầng containerized được định nghĩa trong `fintech_docker`.

---
*Lưu ý: Đây là tài liệu lưu hành nội bộ phục vụ công tác đánh giá Đồ án tốt nghiệp.*
