package com.posadvance.platform.accounting.internal.service;

import com.posadvance.platform.accounting.api.CreateJournalEntryCommand;
import com.posadvance.platform.accounting.api.JournalEntryDto;
import com.posadvance.platform.accounting.api.PostingService;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Stream G QA — snapshot nghĩa vụ ghi sổ (DEC-ACC-02, REVIEW-01/08).
 * Kiểm chứng: ghi sổ theo snapshot đã persist (không theo payload request
 * xung đột), thiếu snapshot thì không dựng lại từ Order, POSTED idempotent,
 * ACCOUNTING chưa hiệu lực thì không tạo nghĩa vụ.
 * Trạng thái: NOT_RUN (chưa chạy trong môi trường agent).
 */
class SalesPostingObligationSnapshotRegressionTest {

        private PostingService postingService;
        private JdbcTemplate jdbc;
        private GroupCapabilityApi capabilityApi;
        private OrganizationBranchApi branchApi;
        private SalesPostingServiceImpl service;

        @BeforeEach
        void setUp() {
                postingService = mock(PostingService.class);
                jdbc = mock(JdbcTemplate.class);
                capabilityApi = mock(GroupCapabilityApi.class);
                branchApi = mock(OrganizationBranchApi.class);
                PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
                when(txManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
                var mappingResolver = mock(SalesPostingAccountMappingResolver.class);

                when(mappingResolver.resolve(anyString(), any(LocalDate.class)))
                                .thenReturn(SalesPostingAccountMappingResolver.DEFAULT_MAPPING);

                when(mappingResolver.resolveVersion(
                                anyString(), org.mockito.ArgumentMatchers.nullable(String.class),
                                any(LocalDate.class)))
                                .thenReturn(SalesPostingAccountMappingResolver.DEFAULT_MAPPING);

                service = new SalesPostingServiceImpl(
                                postingService,
                                jdbc,
                                capabilityApi,
                                branchApi,
                                txManager,
                                mappingResolver);
                when(branchApi.findActiveMerchantBranch("m1"))
                                .thenReturn(Optional.of(new OrganizationBranchApi.Branch("g1", "m1", "s1")));
        }

        private void accountingEffective(boolean effective) {
                when(capabilityApi.state("g1", "m1", "s1", GroupCapabilityApi.Capability.ACCOUNTING))
                                .thenReturn(new GroupCapabilityApi.CapabilityState(
                                                GroupCapabilityApi.Capability.ACCOUNTING, true, true, effective,
                                                effective));
        }

        /** Stub dòng snapshot đọc từ posting_obligations qua RowMapper thật. */
        private void stubSnapshot(String status, LocalDate recognition, String total,
                        String vat, Boolean cash) throws Exception {
                ResultSet rs = mock(ResultSet.class);
                when(rs.getString("status")).thenReturn(status);
                when(rs.getObject("recognition_date", LocalDate.class)).thenReturn(recognition);
                when(rs.getBigDecimal("total_amount"))
                                .thenReturn(total == null ? null : new BigDecimal(total));
                when(rs.getBigDecimal("vat_amount"))
                                .thenReturn(vat == null ? null : new BigDecimal(vat));
                when(rs.getObject("cash_payment")).thenReturn(cash);
                when(rs.getString("actor_id")).thenReturn("actor-1");
                when(jdbc.query(contains("recognition_date, total_amount"), any(RowMapper.class), any(Object[].class)))
                                .thenAnswer(inv -> List.of(((RowMapper<?>) inv.getArgument(1)).mapRow(rs, 0)));
        }

        @Test
        void postsFromPersistedSnapshotNotConflictingRequest() throws Exception {
                accountingEffective(true);
                // Snapshot gốc 110.000 (VAT 10.000, tiền mặt); request sau đó bị
                // điều chỉnh thành 55.000 — ghi sổ phải theo snapshot đầu tiên.
                stubSnapshot("PENDING", LocalDate.of(2026, 12, 1), "110000", "10000", true);
                UUID journalId = UUID.randomUUID();
                when(postingService.postJournal(any())).thenReturn(
                                JournalEntryDto.builder().id(journalId).build());

                service.postPaidSale("m1", "s1", "o1", new BigDecimal("55000"),
                                new BigDecimal("50000"), new BigDecimal("5000"), false, "actor-2",
                                LocalDate.of(2026, 12, 16));

                ArgumentCaptor<CreateJournalEntryCommand> captor = ArgumentCaptor
                                .forClass(CreateJournalEntryCommand.class);
                verify(postingService).postJournal(captor.capture());
                CreateJournalEntryCommand cmd = captor.getValue();
                assertEquals(LocalDate.of(2026, 12, 1), cmd.getPostingDate());
                assertEquals("SALE:o1:PRIMARY", cmd.getBusinessPostingKey());
                // Nợ 1111 (tiền mặt theo snapshot) = 110.000; Có 5111 = 100.000; Có 33311 =
                // 10.000.
                assertEquals(3, cmd.getLines().size());
                assertEquals("1111", cmd.getLines().get(0).getAccountCode());
                assertEquals(0, new BigDecimal("110000").compareTo(cmd.getLines().get(0).getDebitAmount()));
                assertEquals(0, new BigDecimal("100000").compareTo(cmd.getLines().get(1).getCreditAmount()));
                assertEquals(0, new BigDecimal("10000").compareTo(cmd.getLines().get(2).getCreditAmount()));
        }

        @Test
        void missingSnapshotFailsWithoutPosting() throws Exception {
                accountingEffective(true);
                stubSnapshot("PENDING", null, null, null, null);

                service.postPaidSale("m1", "s1", "o2", new BigDecimal("110000"),
                                new BigDecimal("100000"), new BigDecimal("10000"), true, "actor-1",
                                LocalDate.of(2026, 12, 16));

                // Không dựng lại từ payload/Order: không ghi sổ, đánh FAILED đối soát.
                verify(postingService, never()).postJournal(any());
                verify(jdbc).update(contains("SET status = 'FAILED'"), any(Object[].class));
        }

        @Test
        void alreadyPostedIsIdempotent() throws Exception {
                accountingEffective(true);
                stubSnapshot("POSTED", LocalDate.of(2026, 12, 1), "110000", "10000", true);

                service.postPaidSale("m1", "s1", "o3", new BigDecimal("110000"),
                                new BigDecimal("100000"), new BigDecimal("10000"), true, "actor-1",
                                LocalDate.of(2026, 12, 1));

                verify(postingService, never()).postJournal(any());
        }

        @Test
        void accountingInactiveCreatesNoObligation() {
                accountingEffective(false);

                service.postPaidSale("m1", "s1", "o4", new BigDecimal("110000"),
                                new BigDecimal("100000"), new BigDecimal("10000"), true, "actor-1",
                                LocalDate.of(2026, 12, 16));

                verify(jdbc, never()).update(anyString(), any(Object[].class));
                verify(postingService, never()).postJournal(any());
        }

        @Test
        void retryPostedReturnsPostedWithoutIncrement() {
                UUID id = UUID.randomUUID();
                when(jdbc.query(contains("SELECT event_key"), any(RowMapper.class), any(Object[].class)))
                                .thenReturn(List.<String[]>of(new String[] {
                                                "SALE:o5:PRIMARY",
                                                "s1",
                                                "o5",
                                                "POSTED"
                                }));

                assertEquals("POSTED", service.retryObligation("m1", id, "actor-9"));
                verify(jdbc, never()).update(contains("retry_count"), any(Object[].class));
                verify(postingService, never()).postJournal(any());
        }

        @Test
        void retryOtherMerchantObligationNotFound() {
                when(jdbc.query(contains("SELECT event_key"), any(RowMapper.class), any(Object[].class)))
                                .thenReturn(List.of());

                // Nghĩa vụ Merchant khác coi như không tồn tại (cô lập tenant).
                assertEquals(null, service.retryObligation("m-other", UUID.randomUUID(), "actor-9"));
                verify(postingService, never()).postJournal(any());
        }
}
