-- Hoàn ngân sách promotion khi trả hàng một phần (DEC-08, REMAINING_CONTRACTS mục 3).
-- released_amount theo dõi phần đã hoàn trên claim; ledger bất biến theo return
-- bảo đảm một return chỉ release tối đa một lần trên mỗi claim.
ALTER TABLE catalog_schema.promotion_claims
    ADD COLUMN released_amount numeric(19,2) NOT NULL DEFAULT 0;

-- PARTIALLY_RELEASED dài 18 ký tự, vượt varchar(16) của V5_58.
ALTER TABLE catalog_schema.promotion_claims
    ALTER COLUMN status TYPE varchar(20);

-- Claim RELEASED trước contract này đã hoàn toàn bộ discount.
UPDATE catalog_schema.promotion_claims
SET released_amount = discount_amount
WHERE status = 'RELEASED';

ALTER TABLE catalog_schema.promotion_claims
    ADD CONSTRAINT ck_promotion_claim_released
        CHECK (released_amount >= 0 AND released_amount <= discount_amount);

CREATE TABLE catalog_schema.promotion_claim_releases (
    promotion_claim_release_id varchar(255) PRIMARY KEY,
    promotion_claim_id varchar(255) NOT NULL
        REFERENCES catalog_schema.promotion_claims (promotion_claim_id),
    merchant_id varchar(255) NOT NULL,
    return_id varchar(255) NOT NULL,
    released_amount numeric(19,2) NOT NULL CHECK (released_amount >= 0),
    returned_basis numeric(19,4) NOT NULL CHECK (returned_basis > 0),
    total_basis numeric(19,4) NOT NULL CHECK (total_basis >= returned_basis),
    created_at timestamp(6) NOT NULL,
    CONSTRAINT uk_promotion_claim_release_return UNIQUE (promotion_claim_id, return_id)
);
