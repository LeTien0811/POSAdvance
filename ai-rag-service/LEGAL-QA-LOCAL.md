# System Portal: thử hỏi một bản tri thức trước công bố

Chỉ bật trong môi trường QA. Luồng này đọc một revision, không tạo hội thoại,
không ghi vector, không sửa tài liệu, không công bố, không tạo hay bật index.
Merchant TAX_RAG vẫn độc lập và không nhìn thấy các bản này.

## Bật trên Fedora QA

1. Theo hướng dẫn cấu hình local, dùng PostgreSQL QA với pgvector và migration
   `legal_knowledge/0002_legal_review_chunk_digest`. Giữ Core, Django và Ollama
   trên loopback. Không dùng DB công bố thật cho việc kiểm thử.
2. Trong môi trường Django, đặt `LEGAL_QA_QUESTION_ENABLED=true`. Giữ
   `OLLAMA_BASE_URL=http://127.0.0.1:11434` và cấu hình
   `EMBEDDING_PROVIDER=ollama`, `LLM_PROVIDER=ollama`. Dùng cùng
   `EMBEDDING_MODEL` như lúc tạo vector (local mẫu: `bge-m3`, 1.024 chiều),
   và `LLM_MODEL=qwen2.5:3b` nếu đó là model chat local đã cài.
   Khởi động lại Django. Khi tắt flag, nút không khả dụng.
3. Trên Gateway QA, bật route hẹp bằng property
   `app.machine.legal-qa.enabled=true` cùng `gateway.machine-uri=http://127.0.0.1:18089`
   (đổi cổng theo Django thực tế). Route chỉ nhận POST đúng đường dẫn hỏi
   thử, relay token đã xác thực và bỏ Cookie trước khi chuyển tiếp. Không
   cấu hình portal gọi Django hoặc Ollama trực tiếp.
4. Build và mở System Portal với Machine base URL `same-origin`, như luồng
   duyệt tri thức hiện tại. Tác vụ hỏi thử gọi Ollama loopback từ Django,
   không đi qua hàng đợi CHAT của Merchant.

## Cách nghiệm thu

1. Dùng tài khoản nạp có quyền đọc tri thức System. Nạp một TXT thử có
   nguồn và một dữ kiện rõ, ví dụ: “Thời hạn đăng ký thử nghiệm là ngày 30
   tháng 6.” Người nạp xem các đoạn của bản mình nhưng chưa hỏi RAG.
2. Dùng tài khoản duyệt khác để đối chiếu và duyệt. Tạo vector như hướng
   dẫn local (`prepare_legal_embeddings --qa-database TEN_DB_QA --apply` sau
   khi chạy xem trước). Tải lại các đoạn; trạng thái phải đủ vector.
3. Trong chi tiết phiên bản, chọn **Thử hỏi tài liệu này** và hỏi về dữ kiện
   trên. Kiểm tra đoạn trích, nhãn điều/khoản, trang (nếu nguồn có) và nguồn
   gốc. Kiểm tra Network: POST thành công, phản hồi có `meta.traceId`, không
   sao chép token hoặc cookie. Nguồn không đủ thì phải báo **Chưa đủ căn cứ**.
4. Đối chứng: dùng hai tài liệu có mốc khác nhau, hỏi mốc chỉ có ở tài liệu
   kia; không được trích tài liệu kia. Merchant không được gọi endpoint thử
   hỏi. Đổi sang revision khác thì kết quả cũ phải biến mất. Khi bản đã
   công bố, không còn dùng endpoint hỏi thử trước công bố.
5. Tắt `LEGAL_QA_QUESTION_ENABLED` khi kết thúc đợt QA nếu không dùng tiếp.

Endpoint tìm tối đa bốn đoạn gần nhất trong chính revision đã duyệt, qua
cùng model embedding. Model chỉ được chọn một trích dẫn liền mạch có thật
trong các đoạn; backend không trả văn bản model tự diễn giải. Kết quả không
phải xác nhận hiệu lực pháp lý hoặc bằng chứng rằng index công bố hoạt động.
