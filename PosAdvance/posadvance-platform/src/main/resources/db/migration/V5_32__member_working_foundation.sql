-- Cấu trúc staging. Chưa thay thế source cấp quyền và không tự chuyển dữ liệu legacy.
CREATE SCHEMA IF NOT EXISTS membership_schema;

CREATE TABLE membership_schema.member_working_context (
    working_id varchar(255) PRIMARY KEY,
    member_id varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    working_space_id varchar(255) NOT NULL,
    working_scope varchar(16) NOT NULL CHECK (working_scope IN ('GROUP', 'MERCHANT', 'STORE')),
    member_type varchar(16) NOT NULL CHECK (member_type IN ('OWNER', 'STAFF')),
    role_id varchar(255) NOT NULL,
    working_start date NOT NULL,
    working_end date,
    time_zone_id varchar(64) NOT NULL,
    working_status varchar(16) NOT NULL CHECK (working_status IN ('PENDING', 'WORKING', 'INACTIVE')),
    created_by varchar(255) NOT NULL,
    updated_by varchar(255),
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone,
    version bigint NOT NULL,
    CONSTRAINT ck_working_date CHECK (working_end IS NULL OR working_end > working_start),
    CONSTRAINT ck_store_staff CHECK (working_scope <> 'STORE' OR member_type = 'STAFF')
);
CREATE UNIQUE INDEX uq_member_current_work ON membership_schema.member_working_context(member_id)
    WHERE working_status IN ('PENDING', 'WORKING');
CREATE INDEX idx_working_member_status ON membership_schema.member_working_context(member_id, working_status);
CREATE INDEX idx_working_role_status ON membership_schema.member_working_context(role_id, working_status);
CREATE INDEX idx_working_place_status ON membership_schema.member_working_context(working_scope, working_space_id, working_status);

CREATE TABLE membership_schema.member_working_history (
    history_id varchar(255) PRIMARY KEY,
    working_id varchar(255) NOT NULL REFERENCES membership_schema.member_working_context(working_id),
    member_id varchar(255) NOT NULL REFERENCES membership_schema.membership(membership_id),
    working_space_id varchar(255) NOT NULL,
    working_scope varchar(16) NOT NULL CHECK (working_scope IN ('GROUP', 'MERCHANT', 'STORE')),
    group_id varchar(255),
    merchant_id varchar(255),
    store_id varchar(255),
    action varchar(64) NOT NULL,
    before_snapshot jsonb,
    after_snapshot jsonb NOT NULL,
    changed_by varchar(255) NOT NULL,
    changed_at timestamp with time zone NOT NULL,
    reason text
);
CREATE INDEX idx_work_history_member ON membership_schema.member_working_history(member_id, changed_at);
CREATE INDEX idx_work_history_place ON membership_schema.member_working_history(working_scope, working_space_id, changed_at);
CREATE INDEX idx_work_history_group ON membership_schema.member_working_history(group_id, changed_at);
CREATE INDEX idx_work_history_merchant ON membership_schema.member_working_history(merchant_id, changed_at);
CREATE INDEX idx_work_history_store ON membership_schema.member_working_history(store_id, changed_at);

CREATE FUNCTION membership_schema.reject_member_working_history_change() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'APPEND_ONLY_HISTORY';
END;
$$;
CREATE TRIGGER trg_working_history_append_only
    BEFORE UPDATE OR DELETE ON membership_schema.member_working_history
    FOR EACH ROW EXECUTE FUNCTION membership_schema.reject_member_working_history_change();
