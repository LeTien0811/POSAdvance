package com.posadvance.platform.membership.internal.accountstatus;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Worker quét đình chỉ hết hạn (commit 2/4): mỗi 60s lấy tối đa 50
 * member SUSPENDED đã qua suspended_until rồi gọi chung
 * SuspensionExpiryService của commit 1 (lazy expiry) để audit
 * ACCOUNT_SUSPEND_EXPIRED + mail ACCOUNT_STATUS chỉ ghi đúng một lần
 * kể cả khi tranh chấp với gỡ thủ công/đăng nhập. Quét dùng
 * FOR UPDATE SKIP LOCKED trong transaction ngắn để bỏ qua dòng đang bị
 * khóa bởi luồng khác; khóa quét nhả ngay sau khi lấy danh sách id,
 * việc chuyển trạng thái thật do expireSuspensionIfNeeded khóa lại và
 * kiểm tra lại dưới khóa (REQUIRES_NEW) — giữ khóa quét trong lúc gọi
 * REQUIRES_NEW sẽ tự deadlock với chính mình.
 *
 * Bật mặc định, tắt bằng membership.suspend-expiry.enabled=false;
 * lazy expiry vẫn là chốt chặn khi worker tắt.
 */
@Component
@ConditionalOnProperty(name = "membership.suspend-expiry.enabled",
        havingValue = "true", matchIfMissing = true)
public class SuspensionExpiryWorker {

    private static final Logger log = LoggerFactory.getLogger(SuspensionExpiryWorker.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final SuspensionExpiryService expiry;
    private final int batchSize;

    public SuspensionExpiryWorker(JdbcTemplate jdbc,
            PlatformTransactionManager transactionManager,
            SuspensionExpiryService expiry,
            @Value("${membership.suspend-expiry.batch-size:50}") int batchSize) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
        this.expiry = expiry;
        this.batchSize = batchSize;
    }

    /** @return số member vừa được chuyển SUSPENDED hết hạn về ACTIVE. */
    @Scheduled(fixedDelayString = "${membership.suspend-expiry.delay-ms:60000}")
    public int poll() {
        List<String> dueIds;
        try {
            dueIds = transactions.execute(status -> jdbc.query("""
                    SELECT membership_id FROM membership_schema.membership
                    WHERE status = 'SUSPENDED'
                      AND suspended_until IS NOT NULL
                      AND suspended_until <= clock_timestamp()
                    ORDER BY suspended_until
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                    """, (row, rowNum) -> row.getString("membership_id"), batchSize));
        } catch (RuntimeException ex) {
            log.warn("suspend-expiry scan failed: {}", ex.getClass().getSimpleName());
            return 0;
        }
        int expired = 0;
        for (String membershipId : dueIds) {
            try {
                if (expiry.expireSuspensionIfNeeded(membershipId)) {
                    expired++;
                }
            } catch (RuntimeException ex) {
                // Một member lỗi không chặn phần còn lại của batch; lượt
                // quét sau thử lại, lazy expiry vẫn đỡ khi member đăng nhập.
                log.warn("suspend-expiry failed membership={} error={}",
                        membershipId, ex.getClass().getSimpleName());
            }
        }
        if (expired > 0) {
            log.info("suspend-expiry expired={} scanned={}", expired, dueIds.size());
        }
        return expired;
    }
}
