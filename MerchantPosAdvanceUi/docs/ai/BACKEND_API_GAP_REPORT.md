# ⚠️ FINPOS DASHBOARD : BACKEND API GAP REPORT

> **Mục tiêu:** Rà soát và ghi nhận chính xác các khoảng trống API giữa tài liệu UI Blueprint V2 và khả năng thực tế của hệ thống Backend (`posadvance-platform`).  
> **Nguyên tắc:** Phân biệt rõ ràng giữa **REST API đã tồn tại**, **Đề xuất mới (PROPOSED)**, và **Chức năng bị chặn (BLOCKED)**. Tuyệt đối không dùng dữ liệu giả lập (mock data) để che giấu các khoảng trống.

---

## 1. Danh sách các khoảng trống API (API Gaps)

### GAP-01: Báo cáo Doanh thu & Dòng tiền Tổng hợp cấp Business (Cross-Merchant Aggregate)
- **Phân loại:** `BACKEND_API_GAP`
- **Module liên quan:** Reporting / Analytics / Multi-tenant Aggregator.
- **Hiện trạng:** Backend hiện chỉ hỗ trợ truy vấn báo cáo theo từng `merchantId` thông qua Header `X-Merchant-Id`. Chưa có REST Controller hỗ trợ tổng hợp doanh thu, biên lợi nhuận hoặc dòng tiền gộp của tất cả các Merchant mà một người dùng sở hữu.
- **Phương án xử lý trên UI:** Trang `BusinessPage` (`/dashboard/business`) hiển thị danh bạ Merchant/Store và hướng dẫn người dùng chuyển ngữ cảnh sang từng đơn vị cụ thể; các chỉ số tài chính gộp được hiển thị rõ ràng là *"Chưa khả dụng từ máy chủ"*.
- **Đề xuất Contract Backend:**
  - Method/Path: `GET /api/v1/business/aggregate-overview`
  - Headers: Session Cookie
  - Response DTO đề xuất:
    ```json
    {
      "totalMerchants": 3,
      "totalStores": 7,
      "aggregateRevenueVnd": 150000000,
      "pendingActionsCount": 5
    }
    ```
  - Priority: Medium.

---

### GAP-02: Work Queue tập trung đa nghiệp vụ (Cross-Workflow Approval Queue)
- **Phân loại:** `BUSINESS_CONTRACT_GAP`
- **Module liên quan:** Workflow / Tasks / Inbox.
- **Hiện trạng:** Các luồng phê duyệt (hoàn tiền, trả hàng, chính sách, ca làm việc) nằm phân tán ở các module riêng rẽ (`order`, `policy`, `settlement`). Chưa có endpoint tổng hợp một hàng đợi công việc duy nhất cho Owner.
- **Phương án xử lý trên UI:** Không tạo Generic Approval Engine giả ở frontend. Điều hướng người dùng đến từng màn hình chuyên biệt (ví dụ: tab "Lịch sử phê duyệt" trong Policy Manager, danh sách Sales Return).
- **Đề xuất Contract Backend:**
  - Method/Path: `GET /api/v1/work-queue/pending-items?page=0&size=20`
  - Response DTO đề xuất:
    ```json
    {
      "content": [
        {
          "taskId": "uuid",
          "module": "POLICY",
          "title": "Chính sách RETURN_WINDOW v2 chờ duyệt",
          "targetUrl": "/dashboard/policies/{id}",
          "createdAt": "2026-11-24T08:00:00Z"
        }
      ]
    }
    ```
  - Priority: Low.

---

### GAP-03: Kích hoạt Live Tax Checkout & Kê khai tự động cấp quốc gia
- **Phân loại:** `BLOCKED` (Pháp lý & Nghiệp vụ chưa phê duyệt)
- **Module liên quan:** TaxOS / Kê khai thuế (Nghị định 123/2020 & 70/2025/NĐ-CP).
- **Hiện trạng:** Chưa có sự kiểm chứng nghiệp vụ và phê duyệt của kế toán trưởng/chuyên gia thuế đối với việc tự động trích xuất nghĩa vụ thuế pháp định tại quầy checkout POS.
- **Phương án xử lý trên UI:** Chức năng tính thuế tại quầy POS chỉ áp dụng mức thuế tham chiếu đã cấu hình trong sản phẩm; không tự động phát hành hóa đơn điện tử chính thức trực tiếp ra Tổng cục Thuế nếu chưa qua cổng TaxOS kiểm định.

---

### GAP-04: Thao tác Suspend & Retire khẩn cấp trong Policy Manager
- **Phân loại:** `AUTHORIZATION_GAP`
- **Module liên quan:** Policy Governance.
- **Hiện trạng:** Backend `PolicyAssignmentController` đã có endpoint `enable` và `disable`, nhưng các command hủy bỏ vĩnh viễn (Retire) cấp hệ thống yêu cầu quyền System Admin, không expose cho Merchant thông thường.
- **Phương án xử lý trên UI:** Trên giao diện Merchant chỉ hiển thị các thao tác được phép: Soạn thảo Draft, Gửi duyệt, Phê duyệt/Từ chối, Phân phối tới Store, Tạm dừng (Disable), Kích hoạt lại (Enable), và Gỡ phân phối (Unassign). Các nút Suspend khẩn cấp toàn hệ thống được ẩn an toàn.

---

## 2. Bảng tổng hợp trạng thái sẵn sàng tích hợp

| Hạng mục | Trạng thái Backend | Khả năng tích hợp Frontend | Rủi ro |
|---|---|---|---|
| **Policy Manager REST APIs** | `Đã có đầy đủ 6 Controllers` | `Tích hợp 100% qua PolicyService` | Thấp |
| **Store Scope Assignment** | `Đã có REST API` | `Đã tích hợp form gán theo Store/Merchant` | Thấp |
| **Parameter Schema & Validation** | `Đã có REST API` | `Đã tích hợp form động có kiểu (DECIMAL, BOOLEAN, TEXT)` | Thấp |
| **Business Overview Aggregate** | `Chưa có REST API` | `Hiển thị danh bạ & hướng dẫn drill-down` | Không có (An toàn) |
| **Cross-Tenant Work Queue** | `Chưa có REST API` | `Chưa hiển thị widget giả` | Không có (An toàn) |
