-- Bàn giao intent đã commit cho bước tái xác minh quyền; không đại diện cho grant đã thực hiện.
CREATE TABLE merchants_schema.group_iam_projection_delivery (
    issuer varchar(255) NOT NULL,
    subject varchar(255) NOT NULL,
    request_key uuid NOT NULL,
    state varchar(32) NOT NULL DEFAULT 'PENDING_REVALIDATION'
        CHECK (state = 'PENDING_REVALIDATION'),
    queued_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (issuer, subject, request_key),
    FOREIGN KEY (issuer, subject, request_key)
        REFERENCES merchants_schema.group_setup_iam_projection_intent (issuer, subject, request_key)
);
