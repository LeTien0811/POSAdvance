CREATE SCHEMA IF NOT EXISTS notification_schema;

-- Older installations created this table through Hibernate. Preserve those rows and their command keys.
CREATE TABLE IF NOT EXISTS notification_schema.notification_delivery (
    delivery_id varchar(255) PRIMARY KEY,
    command_key varchar(255) NOT NULL UNIQUE,
    source_kind varchar(255) NOT NULL,
    source_id varchar(255) NOT NULL,
    source_revision varchar(255) NOT NULL,
    recipient_kind varchar(255) NOT NULL,
    recipient_id varchar(255) NOT NULL,
    template_key varchar(255) NOT NULL,
    merchant_id varchar(255) NOT NULL,
    store_id varchar(255),
    template_version_id varchar(255) NOT NULL,
    layout varchar(255) NOT NULL,
    layout_version bigint NOT NULL,
    status varchar(255),
    lease_token varchar(255),
    lease_until timestamptz,
    next_attempt timestamptz,
    error_code varchar(255),
    attempts integer NOT NULL,
    created_at timestamptz,
    sent_at timestamptz,
    version bigint
);

ALTER TABLE notification_schema.notification_delivery
    ALTER COLUMN merchant_id DROP NOT NULL,
    ADD COLUMN group_id varchar(255),
    ADD CONSTRAINT ck_notification_delivery_scope CHECK (
        (merchant_id IS NOT NULL AND group_id IS NULL)
        OR (merchant_id IS NULL AND store_id IS NULL AND group_id IS NOT NULL)
    );

-- Hibernate-managed installations can carry generated enum CHECK constraints.
ALTER TABLE notification_schema.notification_delivery
    DROP CONSTRAINT IF EXISTS notification_delivery_source_kind_check,
    DROP CONSTRAINT IF EXISTS notification_delivery_template_key_check;
ALTER TABLE notification_schema.notification_delivery
    ADD CONSTRAINT ck_notification_delivery_source_kind CHECK (source_kind IN
        ('MERCHANT_INVITATION','STORE_INVITATION','GROUP_INVITATION','APPROVAL','WORKING_PROGRESS','WORKING_RENEWAL')),
    ADD CONSTRAINT ck_notification_delivery_template_key CHECK (template_key IN
        ('MERCHANT_INVITATION','STORE_INVITATION','GROUP_INVITATION','APPROVAL_REQUEST','APPROVAL_RESULT',
         'APPROVAL_REJECTED','ROLE_CHANGE_APPLIED','MEMBERSHIP_ASSIGNMENT_APPLIED','WORKING_PROGRESS',
         'WORKING_MANAGER_DIGEST','WORKING_RENEWAL_SIGNATURE','GENERAL_NOTIFICATION'));
