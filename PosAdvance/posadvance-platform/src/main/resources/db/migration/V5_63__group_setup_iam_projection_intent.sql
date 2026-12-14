-- Ghi intent cùng biên nhận setup; không cấp Realm Role trong transaction Core.
CREATE TABLE merchants_schema.group_setup_iam_projection_intent (
    issuer varchar(255) NOT NULL,
    subject varchar(255) NOT NULL,
    request_key uuid NOT NULL,
    revision bigint NOT NULL DEFAULT 1 CHECK (revision = 1),
    recorded_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (issuer, subject, request_key),
    FOREIGN KEY (issuer, subject, request_key)
        REFERENCES merchants_schema.group_setup_receipt (issuer, subject, request_key)
);
