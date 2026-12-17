package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.SalesPostingApi;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * DEC-ACC-02: bộ xử lý khôi phục nội bộ cho nghĩa vụ ghi sổ.
 * Định kỳ thử lại một lô giới hạn các nghĩa vụ PENDING (kẹt sau khi tiến
 * trình chết trước afterCommit) và FAILED (lỗi tạm thời) qua đúng
 * SalesPostingApi.retryObligation hiện có — chỉ từ snapshot bất biến,
 * merchant-scoped, idempotent theo event_key. Đây là tác vụ hệ thống nội
 * bộ, không phải endpoint người dùng nên không dùng permission người dùng;
 * quyền ACCOUNTING_POSTING_RETRY vẫn dành cho retry thủ công qua API.
 * Nghĩa vụ vượt trần retry tự động được để lại cho đối soát thủ công,
 * không thử vô hạn và không tự ý xóa/đóng.
 */
@Component
@EnableScheduling
@Slf4j
@ConditionalOnProperty(name = "accounting.posting-recovery.enabled",
        havingValue = "true", matchIfMissing = true)
public class PostingObligationRecoveryProcessor {

    /** Actor hệ thống ghi vào audit retry, phân biệt với người dùng thật. */
    static final String SYSTEM_ACTOR = "SYSTEM_RECOVERY";

    private final JdbcTemplate jdbcTemplate;
    private final SalesPostingApi salesPostingApi;
    private final int batchSize;
    private final int maxAutoRetries;
    private final long pendingStaleSeconds;
    private final long failedBackoffSeconds;

    public PostingObligationRecoveryProcessor(
            JdbcTemplate jdbcTemplate,
            SalesPostingApi salesPostingApi,
            @Value("${accounting.posting-recovery.batch-size:50}") int batchSize,
            @Value("${accounting.posting-recovery.max-auto-retries:10}") int maxAutoRetries,
            @Value("${accounting.posting-recovery.pending-stale-seconds:300}") long pendingStaleSeconds,
            @Value("${accounting.posting-recovery.failed-backoff-seconds:900}") long failedBackoffSeconds) {
        this.jdbcTemplate = jdbcTemplate;
        this.salesPostingApi = salesPostingApi;
        // Lô luôn bị chặn cứng để một vòng quét không chiếm tài nguyên vô hạn.
        this.batchSize = Math.max(1, Math.min(batchSize, 200));
        this.maxAutoRetries = Math.max(0, maxAutoRetries);
        this.pendingStaleSeconds = Math.max(0, pendingStaleSeconds);
        this.failedBackoffSeconds = Math.max(0, failedBackoffSeconds);
    }

    record Candidate(UUID id, String merchantId, Timestamp updatedAt) {}

    @Scheduled(fixedDelayString = "${accounting.posting-recovery.delay-ms:60000}",
            initialDelayString = "${accounting.posting-recovery.initial-delay-ms:60000}")
    public void recover() {
        List<Candidate> candidates;
        try {
            candidates = findCandidates();
        } catch (Exception e) {
            // Lỗi quét (DB chưa sẵn sàng...) chỉ ghi log, vòng sau thử lại;
            // không làm chết scheduler.
            log.warn("Quét nghĩa vụ ghi sổ để khôi phục thất bại: {}", e.getMessage());
            return;
        }
        int posted = 0;
        for (Candidate candidate : candidates) {
            try {
                if (!claim(candidate)) continue; // instance khác đã nhận
                String status = salesPostingApi.retryObligation(
                        candidate.merchantId(), candidate.id(), SYSTEM_ACTOR);
                if ("POSTED".equals(status)) posted++;
            } catch (Exception e) {
                // Một nghĩa vụ lỗi không chặn các nghĩa vụ còn lại trong lô;
                // trạng thái FAILED/retry_count do retryObligation quản lý.
                log.warn("Khôi phục nghĩa vụ ghi sổ {} thất bại: {}",
                        candidate.id(), e.getMessage());
            }
        }
        if (!candidates.isEmpty()) {
            log.info("Khôi phục nghĩa vụ ghi sổ: quét {}, ghi sổ thành công {}",
                    candidates.size(), posted);
        }
    }

    private List<Candidate> findCandidates() {
        Instant now = Instant.now();
        // PENDING chỉ lấy khi đã cũ (tránh tranh với afterCommit đang chạy);
        // FAILED chờ backoff sau lần thử gần nhất; cả hai đều dưới trần
        // retry tự động. Thứ tự cũ nhất trước để không bỏ đói nghĩa vụ cũ.
        return jdbcTemplate.query("""
                SELECT id, merchant_id, updated_at
                FROM accounting_schema.posting_obligations
                WHERE retry_count < ?
                  AND ((status = 'PENDING' AND updated_at < ?)
                    OR (status = 'FAILED' AND updated_at < ?))
                ORDER BY updated_at ASC
                LIMIT ?
                """, (rs, i) -> new Candidate(
                rs.getObject("id", UUID.class),
                rs.getString("merchant_id"),
                rs.getTimestamp("updated_at")),
                maxAutoRetries,
                Timestamp.from(now.minusSeconds(pendingStaleSeconds)),
                Timestamp.from(now.minusSeconds(failedBackoffSeconds)),
                batchSize);
    }

    /**
     * Nhận việc bằng cập nhật có điều kiện trên updated_at đã đọc: chỉ một
     * instance thắng, instance thua bỏ qua. Đồng thời đẩy updated_at lên
     * hiện tại làm mốc backoff cho vòng quét sau nếu lần thử này thất bại
     * trước khi retryObligation kịp cập nhật.
     */
    private boolean claim(Candidate candidate) {
        int updated = jdbcTemplate.update("""
                UPDATE accounting_schema.posting_obligations
                SET updated_at = now()
                WHERE id = ? AND status IN ('PENDING', 'FAILED') AND updated_at = ?
                """, candidate.id(), candidate.updatedAt());
        return updated == 1;
    }
}
