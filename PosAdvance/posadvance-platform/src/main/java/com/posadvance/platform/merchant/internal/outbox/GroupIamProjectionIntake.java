package com.posadvance.platform.merchant.internal.outbox;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;

import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
@ConditionalOnProperty(name = "identity.group-projection.intake-enabled", havingValue = "true")
public class GroupIamProjectionIntake {
    private final JdbcTemplate jdbc;
    private final java.util.concurrent.ScheduledExecutorService intakeExecutor =
            Executors.newSingleThreadScheduledExecutor();

    @PostConstruct
    void start() {
        // Bộ lập lịch riêng không bật Kafka hay các tác vụ định kỳ khác.
        intakeExecutor.scheduleWithFixedDelay(this::runSafely, 0, 5, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stop() {
        intakeExecutor.shutdownNow();
    }

    private void runSafely() {
        try {
            enqueueCommittedIntents();
        } catch (DataAccessException ex) {
            log.warn("Group IAM projection intake unavailable; will retry ({})", ex.getClass().getSimpleName());
        }
    }


    /** Chỉ chuyển intent đã commit sang hàng đợi; danh tính và quyền phải được kiểm lại trước khi thực thi. */
    public void enqueueCommittedIntents() {
        jdbc.update("""
                INSERT INTO merchants_schema.group_iam_projection_delivery (issuer, subject, request_key)
                SELECT i.issuer, i.subject, i.request_key
                FROM merchants_schema.group_setup_iam_projection_intent i
                WHERE NOT EXISTS (
                    SELECT 1 FROM merchants_schema.group_iam_projection_delivery q
                    WHERE q.issuer = i.issuer AND q.subject = i.subject AND q.request_key = i.request_key
                )
                ORDER BY i.recorded_at, i.issuer, i.subject, i.request_key
                LIMIT 100
                ON CONFLICT (issuer, subject, request_key) DO NOTHING
                """);
    }
}
