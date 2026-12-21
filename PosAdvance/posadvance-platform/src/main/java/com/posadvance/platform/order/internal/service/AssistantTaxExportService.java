package com.posadvance.platform.order.internal.service;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;

/** Authenticated temporary delivery only; no Document, journal, or model-side data access. */
@Service
public class AssistantTaxExportService {
    public enum Format { DOCX, XLSX }
    public record Ticket(String fileCode, Instant expiresAt, String fileName, Format format) {}
    public record Download(String fileName, Format format, byte[] bytes) {}
    record Scope(String merchant, String subject, String issuer, String membership, String store) {}
    record Row(String period, Format format, int bytes, Instant expiresAt) {}
    private static final String TABLE = "order_schema.assistant_tax_exports";
    private static final Set<PosixFilePermission> PRIVATE_DIR = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> PRIVATE_FILE = PosixFilePermissions.fromString("rw-------");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final TaxAggregationService reports;
    private final JdbcTemplate db;
    private final Clock clock;
    private final Path directory;
    private final int ttlSeconds;
    private final int maxBytes;

    @Autowired
    AssistantTaxExportService(TaxAggregationService reports, JdbcTemplate db,
            @Value("${app.tax.assistant-export.directory:}") String directory,
            @Value("${app.tax.assistant-export.ttl-seconds:600}") int ttlSeconds,
            @Value("${app.tax.assistant-export.max-bytes:16777216}") int maxBytes) {
        this(reports, db, Clock.systemUTC(), directory.isBlank()
                ? Path.of(System.getProperty("user.home"), ".local", "state", "posadvance", "tax-assistant-exports")
                : Path.of(directory), ttlSeconds, maxBytes);
    }

    AssistantTaxExportService(TaxAggregationService reports, JdbcTemplate db, Clock clock,
                              Path directory, int ttlSeconds, int maxBytes) {
        if (ttlSeconds < 30 || ttlSeconds > 1800 || maxBytes < 1 || maxBytes > 64 * 1024 * 1024
                || !directory.isAbsolute()) throw new IllegalArgumentException("Invalid temporary tax export configuration");
        this.reports = reports; this.db = db; this.clock = clock; this.directory = directory.normalize();
        this.ttlSeconds = ttlSeconds; this.maxBytes = maxBytes;
    }

    public Ticket create(String period, Format format) {
        var scope = scope(reports.requireTaxReportContext());
        if (format == null) throw invalidFormat();
        var range = SalesTaxReportPeriod.parse(period);
        var now = clock.instant();
        Integer active = db.queryForObject("select count(*) from " + TABLE
                        + " where merchant_id=? and actor_subject=? and actor_issuer=? and membership_id=? and store_context_id=? and expires_at>?",
                Integer.class, scope.merchant(), scope.subject(), scope.issuer(), scope.membership(), scope.store(), dbTime(now));
        if (active != null && active >= 12)
            throw new BusinessException("Bạn đang có quá nhiều tệp tạm. Hãy thử lại khi tệp cũ hết hạn.",
                    HttpStatus.TOO_MANY_REQUESTS, "TAX_ASSISTANT_EXPORT_LIMIT");
        byte[] content = switch (format) {
            case DOCX -> SalesTaxDocxRenderer.render(reports.aggregateForAssistantExport(range.label()));
            case XLSX -> reports.exportXlsx(range.label()).bytes();
        };
        if (content.length == 0 || content.length > maxBytes)
            throw new BusinessException("Tệp vượt giới hạn tải. Vui lòng chọn kỳ ngắn hơn.",
                    HttpStatus.UNPROCESSABLE_ENTITY, "TAX_ASSISTANT_EXPORT_SIZE_LIMIT");
        // The report builder rechecks its own permission; do not issue a ticket after context changed.
        if (!scope.equals(scope(reports.requireTaxReportContext()))) throw forbidden();
        var random = new byte[32];
        RANDOM.nextBytes(random);
        var code = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        var hash = hash(code);
        Path target = directory.resolve(hash);
        var created = clock.instant();
        var expiry = created.plusSeconds(ttlSeconds);
        boolean allocated = false;
        try {
            ensurePrivateDirectory();
            Files.createFile(target, PosixFilePermissions.asFileAttribute(PRIVATE_FILE));
            allocated = true;
            Files.write(target, content, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            db.update("insert into " + TABLE + " (code_hash,merchant_id,actor_subject,actor_issuer,membership_id,store_context_id,"
                            + "report_period,file_format,byte_size,created_at,expires_at) values(?,?,?,?,?,?,?,?,?,?,?)",
                    hash, scope.merchant(), scope.subject(), scope.issuer(), scope.membership(), scope.store(), range.label(),
                    format.name(), content.length, dbTime(created), dbTime(expiry));
        } catch (IOException | DataAccessException | UnsupportedOperationException ex) {
            if (allocated) safeDelete(target);
            throw storageUnavailable();
        }
        return new Ticket(code, expiry, fileName(range.label(), format), format);
    }

    public Download download(String code) {
        var scope = scope(reports.requireTaxReportContext());
        if (code == null || !code.matches("[A-Za-z0-9_-]{43}")) throw notFound();
        var hash = hash(code);
        var now = clock.instant();
        var rows = db.query("select report_period,file_format,byte_size,expires_at from " + TABLE
                        + " where code_hash=? and merchant_id=? and actor_subject=? and actor_issuer=?"
                        + " and membership_id=? and store_context_id=? and expires_at>?",
                (rs, i) -> new Row(rs.getString(1), Format.valueOf(rs.getString(2)), rs.getInt(3),
                        rs.getObject(4, OffsetDateTime.class).toInstant()),
                hash, scope.merchant(), scope.subject(), scope.issuer(), scope.membership(), scope.store(), dbTime(now));
        if (rows.isEmpty()) throw notFound();
        var row = rows.getFirst();
        var target = directory.resolve(hash);
        try {
            verifyPrivateDirectory();
            if (row.bytes() > maxBytes || !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                    || !Files.getPosixFilePermissions(target, LinkOption.NOFOLLOW_LINKS).equals(PRIVATE_FILE))
                throw notFound();
            byte[] content;
            try (var in = Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)) {
                content = in.readNBytes(row.bytes() + 1);
            }
            if (content.length != row.bytes() || !clock.instant().isBefore(row.expiresAt())) throw notFound();
            return new Download(fileName(row.period(), row.format()), row.format(), content);
        } catch (IOException | UnsupportedOperationException ex) {
            throw notFound();
        }
    }

    @Scheduled(fixedDelayString = "${app.tax.assistant-export.cleanup-delay-ms:60000}")
    public void purgeExpired() {
        var now = clock.instant();
        var expired = db.query("select code_hash from " + TABLE + " where expires_at<=? order by expires_at limit 200",
                (rs, i) -> rs.getString(1), dbTime(now));
        boolean hasDirectory = Files.exists(directory, LinkOption.NOFOLLOW_LINKS);
        if (hasDirectory) {
            try { verifyPrivateDirectory(); }
            catch (IOException | UnsupportedOperationException ex) { return; }
        }
        for (var hash : expired) {
            var target = directory.resolve(hash);
            if (!hasDirectory || safeDelete(target))
                db.update("delete from " + TABLE + " where code_hash=? and expires_at<=?", hash, dbTime(now));
        }
        if (!hasDirectory) return;
        // Crash between writing bytes and inserting metadata: remove only old untracked files.
        var cutoff = now.minusSeconds(ttlSeconds + 120L);
        try (DirectoryStream<Path> files = Files.newDirectoryStream(directory,
                p -> p.getFileName().toString().matches("[0-9a-f]{64}"))) {
            int inspected = 0;
            for (var path : files) {
                if (++inspected > 400) break;
                if (Files.getLastModifiedTime(path, LinkOption.NOFOLLOW_LINKS).toInstant().isAfter(cutoff)) continue;
                var linked = db.queryForObject("select exists(select 1 from " + TABLE + " where code_hash=?)",
                        Boolean.class, path.getFileName().toString());
                if (Boolean.FALSE.equals(linked)) safeDelete(path);
            }
        } catch (IOException ignored) { /* A later pass retries; never log file names or content. */ }
    }

    static Scope scope(CurrentActorContext actor) {
        // Same merchant-wide report as the tax page; never turn a Store selector into an independent grant.
        if (actor == null || !present(actor.merchantId(), 128) || !present(actor.subject(), 255)
                || !present(actor.issuer(), 512) || !present(actor.membershipId(), 128)
                || ((actor.nativeStore() || "STORE".equals(actor.membershipScope())) && actor.storeId() == null)
                || (actor.storeId() != null && !present(actor.storeId(), 128))) throw forbidden();
        return new Scope(actor.merchantId(), actor.subject(), actor.issuer(), actor.membershipId(),
                actor.storeId() == null ? "" : actor.storeId());
    }

    private static boolean present(String value, int max) { return value != null && !value.isBlank() && value.length() <= max; }
    private void ensurePrivateDirectory() throws IOException {
        Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(PRIVATE_DIR));
        verifyPrivateDirectory();
    }
    private void verifyPrivateDirectory() throws IOException {
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)
                || !Files.getPosixFilePermissions(directory, LinkOption.NOFOLLOW_LINKS).equals(PRIVATE_DIR)
                || !Files.getOwner(directory, LinkOption.NOFOLLOW_LINKS).equals(directory.getFileSystem()
                        .getUserPrincipalLookupService().lookupPrincipalByName(System.getProperty("user.name"))))
            throw new IOException("Temporary export storage is not private");
    }
    private static boolean safeDelete(Path target) {
        try { Files.deleteIfExists(target); return true; }
        catch (IOException ex) { return false; }
    }
    private static OffsetDateTime dbTime(Instant instant) { return instant.atOffset(ZoneOffset.UTC); }
    private static String fileName(String period, Format format) {
        return "bang-ke-ban-ra-" + period + "." + format.name().toLowerCase(java.util.Locale.ROOT);
    }
    private static String hash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(code.getBytes(java.nio.charset.StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private static BusinessException forbidden() {
        return new BusinessException("Chọn đúng Chuỗi Kinh Doanh và cần quyền báo cáo thuế.",
                HttpStatus.FORBIDDEN, "TAX_ASSISTANT_EXPORT_SCOPE_REQUIRED");
    }
    private static BusinessException notFound() {
        return new BusinessException("Không tìm thấy tệp hoặc tệp đã hết hạn.",
                HttpStatus.NOT_FOUND, "TAX_ASSISTANT_EXPORT_NOT_FOUND");
    }
    private static BusinessException invalidFormat() {
        return new BusinessException("Chọn định dạng Word hoặc Excel.",
                HttpStatus.BAD_REQUEST, "TAX_ASSISTANT_EXPORT_FORMAT_REQUIRED");
    }
    private static BusinessException storageUnavailable() {
        return new BusinessException("Chưa thể tạo tệp tạm. Vui lòng thử lại.",
                HttpStatus.SERVICE_UNAVAILABLE, "TAX_ASSISTANT_EXPORT_STORAGE_UNAVAILABLE");
    }
}
