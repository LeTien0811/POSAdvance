package com.posadvance.platform.group.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.NativeIdentityFenceApi;
import com.posadvance.platform.finance.internal.money.FinanceCapabilityOperations;
import com.posadvance.platform.finance.internal.money.MoneyAccountRepository;
import com.posadvance.platform.finance.internal.money.ObligationRepository;
import com.posadvance.platform.finance.internal.money.ReconcileItemRepository;
import com.posadvance.platform.group.api.CapabilityOperations;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.group.api.GroupQueryApi;
import com.posadvance.platform.group.api.GroupSummary;
import com.posadvance.platform.group.api.GroupWriteApi;
import com.posadvance.platform.group.internal.repository.CapabilityDefinitionRepository;
import com.posadvance.platform.group.internal.repository.GroupCapabilityPersistence;
import com.posadvance.platform.group.internal.repository.GroupCapabilitySelectionRepository;
import com.posadvance.platform.membership.api.membership.MemberWriteApi;
import com.posadvance.platform.membership.api.working.MemberWorkingBootstrapApi;
import com.posadvance.platform.membership.api.working.WorkingContextView;
import com.posadvance.platform.merchant.api.dto.MerchantSummaryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantGroupAssignmentApi;
import com.posadvance.platform.merchant.api.merchant.MerchantWriteApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.merchant.internal.dto.SetupWizardRequest;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;
import com.posadvance.platform.merchant.internal.service.event.MerchantOperatorRegistrationService;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * QA-FIX-01 BLOCKER-04: Setup Wizard thật (orchestration + transaction + receipt
 * + IAM intent trên PostgreSQL) với GroupCapabilityLifecycle và
 * FinanceCapabilityOperations thật; chỉ thay các port biên như
 * GroupSetupReceiptPgTest. FINANCE chưa có MoneyAccount: onboarding commit,
 * FINANCE Selected nhưng chưa Enabled/Effective; retry không trùng dữ liệu;
 * tạo MoneyAccount (readiness thật đổi) rồi activate mới Enabled.
 * Chạy: POSADVANCE_IAM04_TEST_PG_PORT=<port> mvn -Dtest=GroupSetupFinanceDeferredPgTest test
 * NOT_RUN trong môi trường Muse (Maven/PostgreSQL bị chặn).
 */
class GroupSetupFinanceDeferredPgTest {

    @Test
    @SuppressWarnings("unchecked")
    void financeWithoutMoneyAccountCommitsSelectedNotEnabledAndReplayIsIdempotent() {
        String port = System.getenv("POSADVANCE_IAM04_TEST_PG_PORT");
        Assumptions.assumeTrue(port != null && port.matches("[0-9]+"),
                "Cần PostgreSQL thử nghiệm đã migrate, database iam04_setup_fixture");
        var dataSource = new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:" + port + "/iam04_setup_fixture", "postgres", "");
        var jdbc = new JdbcTemplate(dataSource);
        String suffix = UUID.randomUUID().toString();
        String groupId = "group-" + suffix;
        String subject = "subject-" + suffix;
        UUID key = UUID.randomUUID();
        var hasMoneyAccount = new AtomicBoolean(false);

        // Provider FINANCE thật: readiness đọc MoneyAccountRepository.
        var accounts = mock(MoneyAccountRepository.class);
        when(accounts.existsByMerchantIdAndStatus("merchant", "ACTIVE"))
                .thenAnswer(inv -> hasMoneyAccount.get());
        var branches = mock(OrganizationBranchApi.class);
        when(branches.findActiveStoreBranch("store"))
                .thenReturn(Optional.of(new OrganizationBranchApi.Branch(groupId, "merchant", "store")));
        var finance = new FinanceCapabilityOperations(accounts, mock(ObligationRepository.class),
                mock(ReconcileItemRepository.class), branches);
        var definitions = mock(CapabilityDefinitionRepository.class);
        when(definitions.existsByCodeAndStatus("FINANCE", "ACTIVE")).thenReturn(true);
        ObjectProvider<CapabilityOperations> providers = mock(ObjectProvider.class);
        when(providers.stream()).thenAnswer(inv -> Stream.of(finance));
        var groups = mock(GroupQueryApi.class);
        when(groups.lockById(groupId))
                .thenReturn(new GroupSummary(groupId, "Fixture", "Asia/Ho_Chi_Minh", "ACTIVE", 0L));
        var selections = mock(GroupCapabilitySelectionRepository.class);
        when(selections.existsById(any())).thenReturn(true);
        var persistence = new GroupCapabilityPersistence(selections, jdbc);
        var lifecycle = new GroupCapabilityLifecycle(mock(GroupWriteApi.class), groups, branches,
                new CapabilityProviderRegistry(definitions, providers), persistence);

        var service = setupService(jdbc, dataSource, groupId, subject, lifecycle);
        var request = new GroupSetupWizardRequest("Fixture Group", "Asia/Ho_Chi_Minh",
                Set.of(Capability.FINANCE), new SetupWizardRequest());
        authenticate(subject);
        try {
            var result = service.registerGroupOwner(request, key);
            assertEquals(groupId, result.groupId());
            assertEquals(1L, count(jdbc,
                    "SELECT count(*) FROM group_schema.business_groups WHERE group_id = ?", groupId));
            assertEquals(1L, count(jdbc,
                    "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));
            assertEquals(1L, count(jdbc, """
                    SELECT count(*) FROM merchants_schema.group_setup_iam_projection_intent
                    WHERE request_key = ?""", key));
            // Selected đã persist (audit), Enabled chưa có -> chưa Effective.
            assertEquals(1L, count(jdbc, """
                    SELECT count(*) FROM group_schema.capability_selection_audit
                    WHERE group_id = ? AND capability = 'FINANCE' AND selected""", groupId));
            assertEquals(0L, count(jdbc, """
                    SELECT count(*) FROM group_schema.capability_configuration
                    WHERE group_id = ? AND capability = 'FINANCE' AND enabled""", groupId));

            // Retry cùng key + payload: replay, không tạo dữ liệu trùng.
            assertEquals(result, service.registerGroupOwner(request, key));
            assertEquals(1L, count(jdbc,
                    "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));

            // Retry cùng key khác payload: conflict, không ghi thêm.
            var changed = new GroupSetupWizardRequest("Different Group", "Asia/Ho_Chi_Minh",
                    Set.of(Capability.FINANCE), request.organization());
            assertThrows(BusinessException.class, () -> service.registerGroupOwner(changed, key));

            // Có MoneyAccount ACTIVE thật -> activate FINANCE mới Enabled.
            hasMoneyAccount.set(true);
            var tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
            tx.executeWithoutResult(status ->
                    lifecycle.activate(groupId, "merchant", "store", Capability.FINANCE, "member"));
            assertEquals(1L, count(jdbc, """
                    SELECT count(*) FROM group_schema.capability_configuration
                    WHERE group_id = ? AND capability = 'FINANCE' AND enabled""", groupId));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private MerchantOperatorRegistrationService setupService(JdbcTemplate jdbc,
            DriverManagerDataSource dataSource, String groupId, String subject,
            GroupCapabilityLifecycle lifecycle) {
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
        var fence = new NativeIdentityFenceApi() {
            @Override public <T> T withinUsers(List<String> users, Supplier<T> body) {
                return body.get();
            }
            @Override public void requireHeld(String user) { }
        };
        var service = new MerchantOperatorRegistrationService(merchants, membership, working, stores,
                activities, fence, groups, lifecycle, mock(MerchantGroupAssignmentApi.class), jdbc,
                new ObjectMapper());
        var proxy = new ProxyFactory(service);
        var advice = new TransactionInterceptor();
        advice.setTransactionManager(new DataSourceTransactionManager(dataSource));
        advice.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(advice);
        return (MerchantOperatorRegistrationService) proxy.getProxy();
    }

    private void authenticate(String subject) {
        Jwt jwt = Jwt.withTokenValue("fixture").header("alg", "none")
                .issuer("https://issuer.example.test").subject(subject)
                .claim("email_verified", true).claim("email", "qa-fix@example.test").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
    }

    private Long count(JdbcTemplate jdbc, String sql, Object arg) {
        return jdbc.queryForObject(sql, Long.class, arg);
    }
}
