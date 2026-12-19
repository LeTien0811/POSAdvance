-- V5_141: sua lech kieu cot request_fingerprint cua media_asset.
--
-- V5_140 tao cot char(64) nhung entity MediaAsset khai String
-- length=64 nen Hibernate schema validation ky vong varchar(64)
-- va Core khong khoi dong duoc (bpchar vs varchar). V5_140 da ap
-- tren DB QA cua Owner nen khong sua migration cu (checksum);
-- migration nay doi kieu cot sang varchar(64) cho khop entity.
-- SHA-256 hex luon dung 64 ky tu nen khong mat du lieu; bang moi
-- tao o V5_140, chua co dong nghiep vu nao phu thuoc padding cua
-- char. Ra toan bang media_asset doi chieu entity: cac cot con lai
-- (varchar dung length, bigint/long, integer/int, timestamptz/
-- OffsetDateTime) da khop, chi cot nay lech.

SET LOCAL lock_timeout = '5s';

ALTER TABLE media_schema.media_asset
    ALTER COLUMN request_fingerprint TYPE varchar(64);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'media_schema'
          AND table_name = 'media_asset'
          AND column_name = 'request_fingerprint'
          AND data_type = 'character varying'
          AND character_maximum_length = 64
          AND is_nullable = 'NO'
    ) THEN
        RAISE EXCEPTION 'V5_141 request_fingerprint is not varchar(64) NOT NULL';
    END IF;
END $$;
