CREATE TABLE order_schema.order_credit_obligations (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    order_id uuid NOT NULL REFERENCES order_schema.orders (id),
    customer_id uuid,
    source_key varchar(255) NOT NULL,
    kind varchar(255) NOT NULL,
    total_amount numeric(19,4) NOT NULL,
    settled_amount numeric(19,4) NOT NULL,
    finance_obligation_id uuid,
    status varchar(255) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_order_credit_source UNIQUE (merchant_id, source_key)
);

CREATE TABLE order_schema.service_tasks (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    order_id uuid REFERENCES order_schema.orders (id),
    created_by varchar(255) NOT NULL,
    assigned_to varchar(255),
    completed_by varchar(255),
    payment_collected_by varchar(255),
    status varchar(255) NOT NULL,
    due_date date,
    appointment_at timestamptz,
    work_ticket_ref varchar(255),
    created_at timestamptz NOT NULL
);
CREATE INDEX idx_service_tasks_scope_status ON order_schema.service_tasks (merchant_id, store_id, status);

CREATE TABLE order_schema.service_task_handovers (
    id uuid PRIMARY KEY,
    task_id uuid NOT NULL REFERENCES order_schema.service_tasks (id),
    from_member varchar(255),
    to_member varchar(255) NOT NULL,
    reason varchar(255) NOT NULL,
    handed_over_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL
);
CREATE INDEX idx_service_handover_task ON order_schema.service_task_handovers (task_id);
