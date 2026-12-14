package com.posadvance.platform.merchant.internal.service.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.group.api.GroupCapabilityApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.dto.SetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GroupSetupReceiptPgTest {

        @Test
        void rollbackAndReplayUseTheRealSetupReceiptTransaction() {
                String port = System.getenv("POSADVANCE_IAM04_TEST_PG_PORT");
                Assumptions.assumeTrue(port != null && port.matches("[0-9]+"),
                                "Cần PostgreSQL thử nghiệm đã migrate, database iam04_setup_fixture");
                var dataSource = new DriverManagerDataSource(
                                "jdbc:postgresql://127.0.0.1:" + port + "/iam04_setup_fixture", "postgres", "");
                var jdbc = new JdbcTemplate(dataSource);
                String keySuffix = UUID.randomUUID().toString();
                String groupId = "group-" + keySuffix;
                String subject = "subject-" + keySuffix;
                UUID key = UUID.randomUUID();
                var capabilities = mock(GroupCapabilityApi.class);
                var service = setupService(jdbc, dataSource, groupId, subject, capabilities);
                var selected = Set.of(GroupCapabilityApi.Capability.SALES);
                var request = new GroupSetupWizardRequest("Fixture Group", "Asia/Ho_Chi_Minh", selected,
                                new SetupWizardRequest());

                Jwt jwt = Jwt.withTokenValue("fixture").header("alg", "none")
                                .issuer("https://issuer.example.test").subject(subject)
                                .claim("email_verified", true).claim("email", "receipt@example.test").build();
                SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
                try {
                        doThrow(new BusinessException("GROUP_CAPABILITY_NOT_READY", HttpStatus.CONFLICT))
                                        .when(capabilities)
                                        .configureForSetup(groupId, "member", "merchant", "store", selected);

                        assertThrows(BusinessException.class, () -> service.registerGroupOwner(request, key));
                        assertEquals(0L, groupCount(jdbc, groupId));
                        assertEquals(0L, receiptCount(jdbc, key));
                        assertEquals(0L, intentCount(jdbc, key));

                        doNothing().when(capabilities).configureForSetup(groupId, "member", "merchant", "store",
                                        selected);
                        var result = service.registerGroupOwner(request, key);
                        assertEquals(result, service.registerGroupOwner(request, key));
                        assertEquals(groupId, result.groupId());
                        assertEquals(1L, groupCount(jdbc, groupId));
                        assertEquals(1L, receiptCount(jdbc, key));
                        assertEquals(1L, intentCount(jdbc, key));
                        var intake = new com.posadvance.platform.merchant.internal.outbox.GroupIamProjectionIntake(
                                        jdbc);
                        intake.enqueueCommittedIntents();
                        intake.enqueueCommittedIntents();
                        assertEquals("PENDING_REVALIDATION",
                                        jdbc.queryForObject(
                                                        """
                                                                        SELECT state FROM merchants_schema.group_iam_projection_delivery WHERE request_key = ?
                                                                        """,
                                                        String.class, key));

                        var changed = new GroupSetupWizardRequest("Different Group", "Asia/Ho_Chi_Minh", selected,
                                        request.organization());
                        assertThrows(BusinessException.class, () -> service.registerGroupOwner(changed, key));
                        assertEquals(1L, receiptCount(jdbc, key));
                        assertEquals(1L, intentCount(jdbc, key));
                } finally {
                        SecurityContextHolder.clearContext();
                }
        }

        private MerchantOperatorRegistrationService setupService(JdbcTemplate jdbc, DriverManagerDataSource dataSource,
                        String groupId, String subject, GroupCapabilityApi capabilities) {
                var membership = mock(MemberWriteApi.class);
                var groups = mock(GroupWriteApi.class);
                var merchants = mock(MerchantWriteApi.class);
                var working = mock(MemberWorkingBootstrapApi.class);
                var stores = mock(StoreWriteApi.class);
                var activities = mock(BusinessActivitiesService.class);
                when(membership.resolveVerifiedOwnerIdentity(subject)).thenReturn("member");
                when(groups.createForSetup(eq("member"), any(), any())).thenAnswer(call -> {
                        jdbc.update("""
                                        INSERT INTO group_schema.business_groups (group_id, name, time_zone_id, status)
                                        VALUES (?, ?, ?, 'ACTIVE')
                                        """, groupId, call.getArgument(1), call.getArgument(2));
                        return new GroupSummary(groupId, call.getArgument(1), call.getArgument(2), "ACTIVE", 0L);
                });
                when(merchants.createMerchant(null)).thenReturn(new MerchantSummaryDto("merchant", null, null, null));
                when(working.initializeGroupOwner("member", groupId)).thenReturn(
                                new WorkingContextView("working", "member", groupId, "GROUP", "OWNER", "role",
                                                null, null, "Asia/Ho_Chi_Minh", "WORKING", 0L));
                var store = mock(StoreSummaryDto.class);
                when(store.storeId()).thenReturn("store");
                when(stores.createInitialStore(null, "merchant", "working")).thenReturn(store);
                when(activities.matchStoreWithActivities(null, "store")).thenReturn(true);
                when(activities.matchMerchantWithActivities(null, "merchant")).thenReturn(true);

                // Chỉ thay các port biên; transaction, SQL receipt và orchestration chạy thật.
                var fence = new NativeIdentityFenceApi() {
                        @Override
                        public <T> T withinUsers(List<String> users, Supplier<T> body) {
                                return body.get();
                        }

                        @Override
                        public void requireHeld(String user) {
                        }
                };
                var service = new MerchantOperatorRegistrationService(merchants, membership, working, stores,
                                activities,
                                fence, groups, capabilities, mock(MerchantGroupAssignmentApi.class), jdbc,
                                new ObjectMapper());
                var proxy = new ProxyFactory(service);
                var advice = new TransactionInterceptor();
                advice.setTransactionManager(new DataSourceTransactionManager(dataSource));
                advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
                proxy.addAdvice(advice);
                return (MerchantOperatorRegistrationService) proxy.getProxy();
        }

        private Long groupCount(JdbcTemplate jdbc, String id) {
                return jdbc.queryForObject("SELECT count(*) FROM group_schema.business_groups WHERE group_id = ?",
                                Long.class, id);
        }

        private Long receiptCount(JdbcTemplate jdbc, UUID key) {
                return jdbc.queryForObject(
                                "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?",
                                Long.class, key);
        }

        private Long intentCount(JdbcTemplate jdbc, UUID key) {
                return jdbc.queryForObject(
                                """
                                                SELECT count(*) FROM merchants_schema.group_setup_iam_projection_intent WHERE request_key = ?
                                                """,
                                Long.class, key);
        }
}
