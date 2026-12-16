CREATE TABLE group_schema.capability_definition (
    code varchar(32) PRIMARY KEY CHECK (code ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    name varchar(255) NOT NULL,
    description varchar(1000) NOT NULL,
    status varchar(16) NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO group_schema.capability_definition (code, name, description, status) VALUES
    ('FINANCE', 'Thu chi', 'Quản lý tài khoản tiền và nghĩa vụ tài chính.', 'ACTIVE'),
    ('SALES', 'Bán hàng', 'Vận hành bán hàng và nghĩa vụ của đơn bán.', 'ACTIVE'),
    ('INVENTORY', 'Kho', 'Theo dõi và kiểm soát tồn kho.', 'ACTIVE');

ALTER TABLE group_schema.capability_selection
    DROP CONSTRAINT capability_selection_capability_check,
    ADD CONSTRAINT fk_capability_selection_definition FOREIGN KEY (capability)
        REFERENCES group_schema.capability_definition(code);
ALTER TABLE group_schema.capability_configuration
    DROP CONSTRAINT capability_configuration_capability_check,
    ADD CONSTRAINT fk_capability_configuration_definition FOREIGN KEY (capability)
        REFERENCES group_schema.capability_definition(code);
