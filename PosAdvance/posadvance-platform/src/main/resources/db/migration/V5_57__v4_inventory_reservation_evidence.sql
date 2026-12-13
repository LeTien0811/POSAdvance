CREATE TABLE catalog_schema.inventory_holds (
    id uuid PRIMARY KEY,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255) NOT NULL,
    reference_type varchar(16) NOT NULL,
    reference_id uuid NOT NULL,
    reference_version bigint NOT NULL,
    request_key varchar(120) NOT NULL,
    payload_hash varchar(64) NOT NULL,
    status varchar(16) NOT NULL,
    version bigint NOT NULL,
    row_version bigint NOT NULL,
    terminal_key varchar(120),
    order_id uuid,
    completed_by varchar(255),
    created_by varchar(255) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uq_inventory_hold_request UNIQUE (merchant_id, store_id, request_key)
);
CREATE INDEX idx_inventory_hold_scope_state ON catalog_schema.inventory_holds (merchant_id, store_id, status);

CREATE TABLE catalog_schema.inventory_hold_lines (
    id uuid PRIMARY KEY,
    reservation_id uuid NOT NULL REFERENCES catalog_schema.inventory_holds (id),
    source_line_id uuid NOT NULL,
    product_id varchar(255) NOT NULL,
    configuration_id uuid,
    quantity numeric(19,4) NOT NULL CHECK (quantity > 0),
    CONSTRAINT uq_inventory_hold_line UNIQUE (reservation_id, source_line_id)
);

CREATE TABLE catalog_schema.inventory_hold_lots (
    id uuid PRIMARY KEY,
    reservation_id uuid NOT NULL,
    source_line_id uuid NOT NULL,
    configuration_id uuid NOT NULL,
    product_id varchar(255) NOT NULL,
    lot_id varchar(255) NOT NULL,
    quantity numeric(19,4) NOT NULL CHECK (quantity > 0),
    picking_policy varchar(255) NOT NULL,
    CONSTRAINT fk_inventory_held_lot_line FOREIGN KEY (reservation_id, source_line_id)
        REFERENCES catalog_schema.inventory_hold_lines (reservation_id, source_line_id)
);
CREATE INDEX idx_inventory_held_lot_line ON catalog_schema.inventory_hold_lots (reservation_id, source_line_id);

CREATE TABLE catalog_schema.inventory_hold_transitions (
    id uuid PRIMARY KEY,
    reservation_id uuid NOT NULL,
    source_line_id uuid NOT NULL,
    transition_type varchar(16) NOT NULL,
    quantity numeric(19,4) NOT NULL CHECK (quantity > 0),
    request_key varchar(120) NOT NULL,
    payload_hash varchar(64) NOT NULL,
    created_at timestamptz NOT NULL,
    CONSTRAINT uq_inventory_hold_transition UNIQUE (reservation_id, request_key, source_line_id),
    CONSTRAINT fk_inventory_transition_line FOREIGN KEY (reservation_id, source_line_id)
        REFERENCES catalog_schema.inventory_hold_lines (reservation_id, source_line_id)
);
CREATE INDEX idx_inventory_transition_history ON catalog_schema.inventory_hold_transitions (reservation_id, created_at);
