-- PM-06: additive extension of the existing V5.28 table; no policy/version copies.
-- Prepared only. Not executed or validated against a running database in this task.
ALTER TABLE policy_schema.policy_assignment
    ADD COLUMN revision BIGINT NOT NULL DEFAULT 0,
    ADD COLUMN revoked_at TIMESTAMPTZ NULL,
    ADD COLUMN revoked_by UUID NULL;

ALTER TABLE policy_schema.policy_assignment
    ADD CONSTRAINT chk_policy_assign_revision CHECK (revision >= 0),
    ADD CONSTRAINT chk_policy_assign_revocation CHECK (
        (revoked_at IS NULL AND revoked_by IS NULL) OR
        (revoked_at IS NOT NULL AND revoked_by IS NOT NULL AND status = 'DISABLED')
    );

CREATE INDEX idx_policy_assign_live_target
    ON policy_schema.policy_assignment (policy_id, merchant_id, target_scope, target_store_id)
    WHERE revoked_at IS NULL;

-- No exclusion extension/constraint is introduced without inspecting legacy overlaps.
-- PM-06 writers serialize duplicate/window validation using the existing PolicyDefinition
-- row (FOR UPDATE), then lock the assignment and enforce @Version. Direct/manual SQL
-- remains outside this application contract and must not bypass its writer boundary.
