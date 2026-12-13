-- Gate01 fresh-installation baseline: bảng nền Organization/IAM từng chỉ tồn tại
-- qua Hibernate ddl-auto, khiến V5.32+ tham chiếu bảng chưa có DDL trên DB trống.
-- Đặt tại version trống V5.20 (trước V5.32). IF NOT EXISTS để legacy upgrade
-- (đã có bảng) chạy out-of-order không phá dữ liệu; cột do migration sau thêm
-- (V5.35/36/38/39/40/48) cố ý KHÔNG khai ở đây để tránh trùng ALTER.
CREATE SCHEMA IF NOT EXISTS membership_schema;
CREATE SCHEMA IF NOT EXISTS group_schema;
CREATE SCHEMA IF NOT EXISTS store_schema;

CREATE TABLE IF NOT EXISTS membership_schema.membership (
  membership_id varchar(255) PRIMARY KEY, subject varchar(255) NOT NULL,
  first_name text, last_name text, full_name text, email text, phone text,
  status varchar(30) NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz, version bigint NOT NULL DEFAULT 0,
  CONSTRAINT uq_membership_subject UNIQUE (subject));
CREATE TABLE IF NOT EXISTS group_schema.business_groups (
  group_id varchar(255) PRIMARY KEY, name varchar(255) NOT NULL,
  time_zone_id varchar(64) NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz, version bigint NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS store_schema.store (
  store_id varchar(255) PRIMARY KEY, store_code varchar(255) NOT NULL,
  store_type varchar(255) NOT NULL, store_name varchar(255) NOT NULL,
  store_address varchar(255), time_zone_id varchar(64), status varchar(20) NOT NULL,
  store_phone varchar(255), store_version bigint NOT NULL DEFAULT 0,
  created_by varchar(255) NOT NULL, created_at timestamp NOT NULL DEFAULT now(),
  updated_at timestamp, version integer);
CREATE TABLE IF NOT EXISTS merchants_schema.merchant_group_assignments (
  assignment_id varchar(255) PRIMARY KEY, group_id varchar(255) NOT NULL,
  merchant_id varchar(255) NOT NULL, approved_by_membership_id varchar(255) NOT NULL,
  approved_at timestamptz NOT NULL DEFAULT now(), version bigint NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS merchants_schema.merchant_store_assignments (
  merchant_id varchar(255) NOT NULL, store_id varchar(255) NOT NULL,
  status varchar(255) NOT NULL, assigned_by varchar(255) NOT NULL,
  assigned_by_domain varchar(255) NOT NULL, assigned_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (merchant_id, store_id));
CREATE TABLE IF NOT EXISTS membership_schema.group_member_assignment (
  group_member_assignment_id varchar(255) PRIMARY KEY, group_id varchar(255) NOT NULL,
  member_id varchar(255) NOT NULL, membership_type varchar(30) NOT NULL,
  working_scope varchar(30) NOT NULL, working_status varchar(30) NOT NULL,
  first_activated_at timestamptz, ended_at timestamptz, assigned_by varchar(255),
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz,
  version bigint NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS membership_schema.member_merchant_assignment (
  member_merchant_assignment_id varchar(255) PRIMARY KEY, merchant_id varchar(255) NOT NULL,
  member_id varchar(255) NOT NULL, membership_type varchar(255) NOT NULL,
  working_scope varchar(255) NOT NULL, working_status varchar(30) NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz,
  assigned_by varchar(255), invitation_id varchar(255), first_activated_at timestamptz,
  ended_at timestamptz, version bigint NOT NULL DEFAULT 0);
CREATE TABLE IF NOT EXISTS membership_schema.store_membership_assignment (
  store_id varchar(255) NOT NULL, membership_id varchar(255) NOT NULL,
  membership_type varchar(30) NOT NULL, source_domain varchar(10),
  merchant_assignment_id varchar(255), working_status varchar(30) NOT NULL,
  assigned_by varchar(255), assigned_at timestamptz NOT NULL DEFAULT now(),
  first_activated_at timestamptz, ended_at timestamptz, version bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (store_id, membership_id));
CREATE TABLE IF NOT EXISTS membership_schema.membership_roles_assignment (
  membership_role_id varchar(255) PRIMARY KEY, membership_id varchar(255) NOT NULL,
  role_id varchar(255) NOT NULL, work_assignment_id varchar(255),
  work_assignment_domain varchar(255), assignment_revision bigint,
  assigned_by varchar(255) NOT NULL, revoked_at timestamp, revoked_by varchar(255),
  assigned_at timestamp NOT NULL DEFAULT now());
CREATE TABLE IF NOT EXISTS membership_schema.work_terms (
  term_id varchar(255) PRIMARY KEY, assignment_id varchar(255) NOT NULL,
  assignment_domain varchar(16) NOT NULL, revision bigint NOT NULL,
  start_date date NOT NULL, end_date date, time_zone_id varchar(64) NOT NULL,
  created_by varchar(255) NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT uk_work_term_revision UNIQUE (assignment_id, assignment_domain, revision));
CREATE TABLE IF NOT EXISTS membership_schema.invitation (
  invitation_id varchar(255) PRIMARY KEY, target_id varchar(255) NOT NULL,
  target_domain varchar(10) NOT NULL, invited_by_domain varchar(30) NOT NULL,
  membership_type varchar(30) NOT NULL, issuer_subject text NOT NULL, email text NOT NULL,
  first_name varchar(120) NOT NULL, last_name varchar(120) NOT NULL, phone varchar(255),
  role_proposal jsonb NOT NULL, store_scope_proposal jsonb, status varchar(30) NOT NULL,
  token_hash varchar(255), generation text NOT NULL, expires_at timestamptz NOT NULL,
  invited_by varchar(255) NOT NULL, accepted_membership_id varchar(255),
  accepted_merchant_assignment_id varchar(255), accepted_at timestamptz,
  accepted_identity_id varchar(255), created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz, delivery_status varchar(255), delivery_channel varchar(255),
  delivery_attempts integer, delivery_next_attempt_at timestamptz,
  delivery_lease_until timestamptz, delivery_error_code varchar(255));
CREATE INDEX IF NOT EXISTS idx_group_member_status ON membership_schema.group_member_assignment(member_id, working_status);
CREATE INDEX IF NOT EXISTS idx_mma_membership_status ON membership_schema.member_merchant_assignment(member_id, working_status);
CREATE INDEX IF NOT EXISTS idx_mma_merchant_status ON membership_schema.member_merchant_assignment(merchant_id, working_status);

ALTER TABLE authorization_schema.business_roles ADD COLUMN IF NOT EXISTS initial_role boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS authorization_schema.merchant_roles_assignment (
  merchant_role_id varchar(255) PRIMARY KEY,
  merchant_id varchar(255) NOT NULL,
  role_id varchar(255) NOT NULL,
  status varchar(255) NOT NULL,
  created_by varchar(255),
  created_at timestamp(6) NOT NULL DEFAULT now(),
  updated_at timestamp(6),
  CONSTRAINT uk_merchant_roles_assignment UNIQUE (merchant_id, role_id)
);
CREATE INDEX IF NOT EXISTS idx_roles_merchant_status ON authorization_schema.merchant_roles_assignment(merchant_id, status);

ALTER TABLE membership_schema.membership_roles_assignment ADD COLUMN IF NOT EXISTS status varchar(255) NOT NULL DEFAULT 'ACTIVE';

ALTER TABLE membership_schema.store_membership_assignment ADD COLUMN IF NOT EXISTS assignment_id varchar(255);
