package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static com.posadvance.platform.order.internal.service.AssistantTaxExportService.Format.XLSX;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AssistantTaxExportPgTest {
    static final byte[] BYTES = "synthetic-test-xlsx".getBytes(StandardCharsets.UTF_8);
    @TempDir Path root;
    private final TaxAggregationService reports = mock(TaxAggregationService.class);
    private final MutableClock clock = new MutableClock();
    private JdbcTemplate db;
    private AssistantTaxExportService exports;
    private Path directory;

    @BeforeEach
    void setup() {
        String url = System.getenv("POSADVANCE_ASSISTANT_TEST_PG_URL");
        assumeTrue(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/assistant_export_qa"),
                "Requires a separate loopback assistant_export_qa PostgreSQL fixture.");
        var data = new DriverManagerDataSource(url.toString(), System.getenv("POSADVANCE_ASSISTANT_TEST_PG_USER"),
                System.getenv("POSADVANCE_ASSISTANT_TEST_PG_PASSWORD"));
        db = new JdbcTemplate(data);
        db.execute("create schema if not exists order_schema");
        db.execute("drop table if exists order_schema.assistant_tax_exports");
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V5_165__assistant_tax_export_ttl.sql")).execute(data);
        directory = root.resolve("reports");
        exports = new AssistantTaxExportService(reports, db, clock, directory, 60, 1024);
        when(reports.requireTaxReportContext()).thenReturn(actor("merchant-a", "user-a", "memb-a", "issuer-a", null));
        when(reports.exportXlsx("2026-12")).thenReturn(new TaxAggregationService.WorkbookExport("2026-12", BYTES));
    }

    @Test
    void ownerMayReadOnlyWhilePermissionStillCurrentAndMetadataNeverStoresToken() throws Exception {
        var ticket = exports.create(" 2026-12 ", XLSX);
        assertThat(ticket.fileCode()).matches("[A-Za-z0-9_-]{43}");
        assertThat(ticket.expiresAt()).isEqualTo(clock.instant().plusSeconds(60));
        assertThat(ticket.fileName()).isEqualTo("bang-ke-ban-ra-2026-12.xlsx");
        assertThat(exports.download(ticket.fileCode()).bytes()).isEqualTo(BYTES);
        var hash = db.queryForObject("select code_hash from order_schema.assistant_tax_exports", String.class);
        assertThat(hash).matches("[0-9a-f]{64}").isNotEqualTo(ticket.fileCode());
        assertThat(Files.getPosixFilePermissions(directory)).isEqualTo(PosixFilePermissions.fromString("rwx------"));
        assertThat(Files.getPosixFilePermissions(directory.resolve(hash))).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        when(reports.requireTaxReportContext()).thenThrow(new BusinessException("denied", HttpStatus.FORBIDDEN));
        assertThat(assertThrows(BusinessException.class, () -> exports.download(ticket.fileCode())).getStatus())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void differentSubjectMerchantIssuerAndMembershipGetOpaqueNotFound() {
        var ticket = exports.create("2026-12", XLSX);
        for (var wrong : List.of(actor("merchant-a", "user-b", "memb-a", "issuer-a", null),
                actor("merchant-b", "user-a", "memb-a", "issuer-a", null),
                actor("merchant-a", "user-a", "memb-b", "issuer-a", null),
                actor("merchant-a", "user-a", "memb-a", "issuer-b", null))) {
            when(reports.requireTaxReportContext()).thenReturn(wrong);
            assertThat(assertThrows(BusinessException.class, () -> exports.download(ticket.fileCode())).getErrorCode())
                    .isEqualTo("TAX_ASSISTANT_EXPORT_NOT_FOUND");
        }
    }

    @Test
    void expiryIsEnforcedBeforeCleanerAndCleanerRemovesBytesMetadataAndCrashOrphans() throws Exception {
        var ticket = exports.create("2026-12", XLSX);
        var orphan = directory.resolve("a".repeat(64));
        Files.writeString(orphan, "qa");
        Files.setLastModifiedTime(orphan, FileTime.from(clock.instant().minusSeconds(7200)));
        clock.now = ticket.expiresAt();
        assertThat(assertThrows(BusinessException.class, () -> exports.download(ticket.fileCode())).getErrorCode())
                .isEqualTo("TAX_ASSISTANT_EXPORT_NOT_FOUND");
        exports.purgeExpired();
        assertThat(db.queryForObject("select count(*) from order_schema.assistant_tax_exports", Integer.class)).isZero();
        try (var paths = Files.list(directory)) { assertThat(paths.toList()).isEmpty(); }
    }

    @Test
    void storeContextUsesSameReportAuthorityButTicketCannotMoveAndSizeCapDoesNotWriteMetadata() {
        when(reports.requireTaxReportContext()).thenReturn(actor("merchant-a", "user-a", "memb-a", "issuer-a", "store-a"));
        var inStore=exports.create("2026-12", XLSX);
        assertThat(exports.download(inStore.fileCode()).bytes()).isEqualTo(BYTES);
        when(reports.requireTaxReportContext()).thenReturn(actor("merchant-a", "user-a", "memb-a", "issuer-a", null));
        assertThat(assertThrows(BusinessException.class, () -> exports.download(inStore.fileCode())).getErrorCode())
                .isEqualTo("TAX_ASSISTANT_EXPORT_NOT_FOUND");
        when(reports.exportXlsx("2026-12")).thenReturn(new TaxAggregationService.WorkbookExport("2026-12", new byte[1025]));
        assertThat(assertThrows(BusinessException.class, () -> exports.create("2026-12", XLSX)).getErrorCode())
                .isEqualTo("TAX_ASSISTANT_EXPORT_SIZE_LIMIT");
        assertThat(db.queryForObject("select count(*) from order_schema.assistant_tax_exports", Integer.class)).isEqualTo(1);
    }

    private static CurrentActorContext actor(String merchant, String subject, String member, String issuer, String store) {
        return new CurrentActorContext("GROUP", subject, member, merchant, "GROUP_OWNER",
                MembershipDomain.GROUP, store, null, null, null, null, null, issuer, "ACTIVE", null, null);
    }

    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-12-21T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
