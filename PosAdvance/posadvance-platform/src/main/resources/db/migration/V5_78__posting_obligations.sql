-- DEC-ACC-02: nghĩa vụ ghi sổ bền vững (durable posting obligation).
-- Khi ACCOUNTING đang hiệu lực mà ghi sổ thất bại, nghĩa vụ phải được lưu lại
-- để đối soát/thử lại có kiểm soát; log cảnh báo đơn thuần là không đủ.
-- Bảng additive, không sửa dữ liệu hiện có. event_key duy nhất bảo đảm
-- một sự kiện nghiệp vụ chỉ có một nghĩa vụ, thử lại không tạo trùng.
CREATE TABLE IF NOT EXISTS accounting_schema.posting_obligations (
    id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    merchant_id    varchar(255) NOT NULL,
    store_id       varchar(255),
    source_type    varchar(100) NOT NULL,
    source_id      varchar(255) NOT NULL,
    event_key      varchar(255) NOT NULL,
    status         varchar(20)  NOT NULL DEFAULT 'PENDING',
    failure_reason text,
    retry_count    integer      NOT NULL DEFAULT 0,
    journal_id     uuid,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_posting_obligations_event_key UNIQUE (event_key),
    CONSTRAINT ck_posting_obligations_status CHECK (status IN ('PENDING', 'POSTED', 'FAILED'))
);

-- Truy vấn đối soát: các nghĩa vụ chưa ghi sổ của một Merchant.
CREATE INDEX IF NOT EXISTS ix_posting_obligations_merchant_status
    ON accounting_schema.posting_obligations (merchant_id, status, created_at);
