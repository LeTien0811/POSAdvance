package com.posadvance.platform.merchant.api.excel;

import java.time.Instant;
import java.util.*;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

public interface ExcelTemplateApi {
    enum Kind {
        SHIFT_OPEN, SHIFT_CLOSE, STOCK_DAILY_COUNT, STOCK_MONTHLY_COUNT
    }

    record Version(UUID id, UUID familyId, int revision, String merchantId, Kind kind, List<String> storeIds,
            @JsonFormat (shape = JsonFormat.Shape.STRING) Instant validFrom,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Instant validTo,
            String filename, String checksum, String createdBy,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Instant createdAt,
            @JsonIgnore byte[] bytes) {
        public Version {
            storeIds = List.copyOf(storeIds);
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    record Usage(UUID id, UUID versionId, String merchantId, String storeId, String businessRef, String dataHash,
            String actorId,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Instant at,
            String checksum, @JsonIgnore byte[] bytes) {
        public Usage {
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    Version effective(String storeId, Kind kind);

    void recordUsage(Usage usage);

    Usage usage(UUID id, String storeId, String businessRef);

    void requireUsable(UUID versionId, String storeId, Kind kind);
}
