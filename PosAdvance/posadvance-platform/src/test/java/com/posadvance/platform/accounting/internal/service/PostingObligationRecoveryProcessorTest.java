package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.SalesPostingApi;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Bộ khôi phục: claim một instance, lỗi một nghĩa vụ không chặn lô. NOT_RUN. */
class PostingObligationRecoveryProcessorTest {

    @Test
    @SuppressWarnings("unchecked")
    void retriesClaimedCandidatesAndContinuesOnFailure() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        SalesPostingApi api = mock(SalesPostingApi.class);
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID claimedByOther = UUID.randomUUID();
        Timestamp stale = Timestamp.valueOf("2026-12-16 10:00:00");
        var candidates = List.of(
                new PostingObligationRecoveryProcessor.Candidate(first, "m1", stale),
                new PostingObligationRecoveryProcessor.Candidate(second, "m2", stale),
                new PostingObligationRecoveryProcessor.Candidate(claimedByOther, "m3", stale));
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                .thenReturn(candidates);
        when(jdbc.update(anyString(), eq(first), eq(stale))).thenReturn(1);
        when(jdbc.update(anyString(), eq(second), eq(stale))).thenReturn(1);
        when(jdbc.update(anyString(), eq(claimedByOther), eq(stale))).thenReturn(0);
        when(api.retryObligation("m1", first, "SYSTEM_RECOVERY"))
                .thenThrow(new RuntimeException("posting down"));
        when(api.retryObligation("m2", second, "SYSTEM_RECOVERY")).thenReturn("POSTED");

        new PostingObligationRecoveryProcessor(jdbc, api, 50, 10, 300, 900).recover();

        verify(api).retryObligation("m1", first, "SYSTEM_RECOVERY");
        verify(api).retryObligation("m2", second, "SYSTEM_RECOVERY");
        verify(api, never()).retryObligation(eq("m3"), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void scanFailureDoesNotKillScheduler() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        SalesPostingApi api = mock(SalesPostingApi.class);
        when(jdbc.query(anyString(), any(RowMapper.class), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("db down"));

        new PostingObligationRecoveryProcessor(jdbc, api, 50, 10, 300, 900).recover();

        verifyNoInteractions(api);
    }
}
