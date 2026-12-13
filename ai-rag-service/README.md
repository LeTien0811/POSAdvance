# POS Advance — Machine Service (ứng viên Django/DRF, NOT RUN)

Machine Service phục vụ hỏi đáp pháp luật/thuế có căn cứ và hỗ trợ soạn hồ
sơ thuế nháp. Không sở hữu danh tính, quyền hoặc ledger nghiệp vụ; không tự
nộp tờ khai, ghi sổ, giao dịch tài chính hay đổi tồn kho.

Đặc tả chính thức: Notion export Machine Service (10 module, MCS-01–48,
REST API Contract v1, KR-01/KR-02). Ma trận đối chiếu:
`deliverables/MACHINE_SERVICE_MATRIX.md`; kiến trúc:
`deliverables/MACHINE_SERVICE_ARCHITECTURE.md`. Trạng thái: source ứng viên
đã viết, **NOT RUN** (chưa build/test/migration/server/Kafka/model).

## Cấu trúc 10 module

```text
apps/
  common/                 identity, Authorization client, lỗi problem+json,
                          envelope, event publisher port, text/chunking
  rule_governance/        MCS-01–04  quy tắc AI, duyệt 4 mắt, bundle
  legal_knowledge/        MCS-05–08, 26, 28, 32  tri thức pháp lý KR-01/KR-02
  ai_orchestration/       MCS-24, 33, 38–41, 43, 44, 46  AI request/outbox/verify
  model_lifecycle/        MCS-23, 29, 35–37  registry/benchmark/fine-tune/quant
  inference_runtime/      MCS-19, 42, 47  GPU lease/quota/provider adapters
  job_management/         MCS-20–22, 30, 45, 48  job/retry/DLQ/observability
  membership_projection/  MCS-09–12, 31  snapshot chỉ đọc, không cấp quyền
  document_workspace/     MCS-13–16, 25  tài liệu/khung thuế nháp/purge
  conversation/           MCS-17, 18, 27  khung chat/message/citation
  data_governance/        MCS-34  policy/legal hold/audit append-only
frontend-snippet/         AI Assistant tham chiếu, chưa nối Angular
```

API prefix service-local `/api/v1` (Gateway có thể map public prefix khác).
Lỗi `application/problem+json`; thành công bọc `data/meta.traceId`; job async
trả `202 + statusUrl`. Permission code theo Contract v1 từng MCS
(`machine.*`), chờ Authorization registry chốt canonical.

## Ranh giới bảo mật

- Keycloak JWT chứng minh danh tính; Gateway/Authorization xác minh
  actor/tenant/resource/action và revalidate khi job chờ hàng đợi/đọc kết quả.
- Membership projection không cấp quyền; Group không mặc nhiên truy xuất
  mọi Merchant; tenant do client khai không được tin.
- Chỉ tri thức đã người duyệt (KR-02), thuộc index release ACTIVE và đúng
  hiệu lực mới vào retrieval; Business Facts lấy qua API nghiệp vụ có kiểm
  quyền, không embedding toàn bộ giao dịch.
- Tài liệu truy xuất là dữ liệu không đáng tin; AI không có công cụ thực thi
  nghiệp vụ. Thiếu cấu hình Authorization/model thì fail-closed, không fake.

## Model baseline (chưa chọn thắng, chờ benchmark)

BGE-M3 (embedding 1024), BGE-Reranker-v2-m3, Qwen3-4B, Gemma 3 4B QAT.
Ollama/GPT-OSS/cloud qua adapter trong `inference_runtime/providers.py`.
RTX 4050 6GB mặc định 1 generation in-flight.

## Chạy trên Fedora (chỉ sau khi Owner cấp phép thực thi)

```bash
cd ai-rag-service
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env   # điền giá trị local thật, không commit
# PostgreSQL: CREATE EXTENSION IF NOT EXISTS vector;
python manage.py makemigrations   # sinh migration cho 10 module, rà soát tay
python manage.py migrate
python manage.py test apps
python manage.py runserver 127.0.0.1:8001
```

Migration chưa sinh trong ứng viên này (không chạy lệnh khi chưa được phép);
schema PostgreSQL tách theo module và worker Kafka/GPU là bước tiếp theo
theo lộ trình MCS, xem Matrix phần BLOCKED_DECISION.
