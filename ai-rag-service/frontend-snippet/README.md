# Angular AI Assistant — contract tích hợp (snippet tham chiếu)

Chưa nối vào `MerchantPosAdvanceUi`. Agent Angular/Lead tích hợp sau khi
Java Core chốt Authorization contract và View/Action cho AI Assistant.

- UI dùng global stylesheet, design token và Shared Components hiện có
  (`MerchantPosAdvanceUi/src/styles.css`, PrimeNG preset Aura); không theme
  riêng, không hard-code màu HEX/RGB/HSL trong component.
- Tạo câu hỏi: `POST /api/v1/ai/requests` `{conversationId, requestType:
  "TAX_RAG", prompt, effectiveAt?}` + header `Idempotency-Key` → `202
  {data:{requestId,status,statusUrl}}`. Không gửi group/merchant/store id
  làm thẩm quyền; `context.merchantId` nếu có chỉ là yêu cầu chọn phạm vi.
- Kết quả: poll `GET /api/v1/ai/requests/{requestId}` và
  `GET /api/v1/ai/requests/{requestId}/result` (409 = chưa sẵn sàng).
  Reconnect vẫn lấy được kết quả từ DB (MCS-44).
- Hiển thị citation (điều/khoản, nguồn), trạng thái xử lý, giới hạn câu trả
  lời AI và trạng thái không đủ căn cứ; không trình bày AI như sự thật pháp lý.
- Trạng thái UI bắt buộc: loading, empty, 401/403 access-denied, 429 quota,
  503 Authorization/model chưa sẵn sàng, lỗi nghiệp vụ problem+json.
- Hiển thị action theo Backend View/Action; không suy diễn quyền từ JWT role.
