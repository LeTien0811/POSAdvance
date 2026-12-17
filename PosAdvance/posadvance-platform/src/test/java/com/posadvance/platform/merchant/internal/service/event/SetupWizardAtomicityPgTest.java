package com.posadvance.platform.merchant.internal.service.event;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.AuthenticatedIdentity;
import com.posadvance.platform.common.context.InvitationIdentityProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.group.api.GroupCapabilityApi.Capability;
import com.posadvance.platform.membership.api.working.MemberWorkingQueryApi;
import com.posadvance.platform.merchant.api.dto.ActivitiesRequest;
import com.posadvance.platform.merchant.api.dto.CreateMerchantRequest;
import com.posadvance.platform.merchant.internal.dto.GroupOrganizationSetupRequest;
import com.posadvance.platform.merchant.internal.dto.GroupSetupWizardRequest;
import com.posadvance.platform.store.api.StoreActivityApi;
import com.posadvance.platform.store.api.StoreWriteApi;
import com.posadvance.platform.store.api.dto.StoreCreateRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import com.posadvance.platform.membership.internal.controller.invitation.StaffInvitationController;
import com.posadvance.platform.membership.internal.controller.invitation.StoreInvitationController;
import com.posadvance.platform.membership.internal.dto.invitation.CreateStoreInvitationRequest;
import com.posadvance.platform.membership.internal.service.invitation.InvitationLifecycleService;
import com.posadvance.platform.membership.api.invitation.InvitationTokens;
import java.time.LocalDate;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử tích hợp PostgreSQL thực tế cho tính nguyên tử của Setup Wizard
 * (BUG-IAM-001)
 * qua Spring CGLIB proxy và xác minh dữ liệu bằng connection PostgreSQL độc
 * lập.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
// Close the cached context and unregister its authoritative actor provider before subsequent unit tests.
@org.springframework.test.annotation.DirtiesContext(classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "spring.datasource.username=qa_core_user",
        "spring.datasource.password=qa_core_pass",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:18080/realms/posadvance-qa",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:18080/jwks",
        "spring.kafka.listener.auto-startup=false",
        "outbox.publisher.enabled=false",
        "notification.delivery.enabled=false",
        "staff.invitation.web-url=https://portal.example.test",
        "keycloak.auth-server-url=http://127.0.0.1:18080",
        "keycloak.realm=posadvance-qa",
        "keycloak.client-id=qa",
        "keycloak.client-secret=qa",
        "staff.invitation.token-key=qa-ephemeral-invitation-key-longer-than-32-chars",
        "finance.security.aes-secret-key=0123456789abcdef0123456789abcdef",
        "app.authorization.group-owner-role-code=GROUP_OWNER"
})
class SetupWizardAtomicityPgTest {

    private static final String PG_PORT = System.getenv("POSADVANCE_SETUP_TEST_PG_PORT");
    private static final String PG_URL = "jdbc:postgresql://127.0.0.1:" + PG_PORT + "/posadvance_bug_iam_001_test";
    private static final String PG_USER = "qa_core_user";
    private static final String PG_PASS = "qa_core_pass";
    private static final String ISSUER = "http://127.0.0.1:18080/realms/posadvance-qa";

    @Autowired
    private MerchantOperatorRegistrationService registrationService;

    @Autowired
    private StoreActivityApi storeActivityApi;

    @Autowired
    private StoreWriteApi storeWriteApi;

    @Autowired
    private AuthorizationApi authorizationApi;

    @Autowired
    private MemberWorkingQueryApi workingQueryApi;

    @Autowired
    private StaffInvitationController staffInvitationController;

    @Autowired
    private StoreInvitationController storeInvitationController;

    @Autowired
    private InvitationTokens invitationTokens;

    @Autowired
    private InvitationLifecycleService invitationLifecycle;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private InvitationIdentityProvider invitationIdentityProvider;

    private final List<String> createdSubjects = new ArrayList<>();
    private final List<String> createdGroupIds = new ArrayList<>();
    private final List<String> createdMerchantIds = new ArrayList<>();
    private final List<String> createdStoreIds = new ArrayList<>();
    private final List<UUID> createdKeys = new ArrayList<>();

    @DynamicPropertySource
    static void postgresFixture(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> PG_URL);
    }

    @BeforeAll
    static void checkPgAvailable() {
        Assumptions.assumeTrue(PG_PORT != null && PG_PORT.matches("[0-9]+"), "Cần PostgreSQL dùng riêng cho fixture");
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(PG_PORT)), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "Không kết nối được PostgreSQL fixture");
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private void authenticate(String subject) {
        Jwt jwt = Jwt.withTokenValue("test-token-" + subject)
                .header("alg", "none")
                .issuer(ISSUER)
                .subject(subject)
                .claim("email_verified", true)
                .claim("email", subject + "@posadvance.test")
                .claim("name", "Owner " + subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));
        when(invitationIdentityProvider.currentVerified())
                .thenAnswer(inv -> {
                    var auth = SecurityContextHolder.getContext().getAuthentication();
                    if (auth instanceof JwtAuthenticationToken tok) {
                        var j = tok.getToken();
                        return new AuthenticatedIdentity(j.getSubject(), j.getClaimAsString("email"), true);
                    }
                    return new AuthenticatedIdentity(subject, subject + "@posadvance.test", true);
                });
    }

    private List<String> fetchTwoActivityIds() {
        ensureGroupOwnerRoleSeeded();
        List<String> ids = jdbc.queryForList(
                "SELECT activities_id FROM merchants_schema.business_activities ORDER BY code LIMIT 3",
                String.class);
        assertTrue(ids.size() >= 2, "Cần ít nhất 2 business_activities seed trong QA DB");
        return ids;
    }

    private void ensureGroupOwnerRoleSeeded() {
        jdbc.update(
                """
                        INSERT INTO authorization_schema.business_roles
                            (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, created_at, updated_at, version)
                        VALUES ('iam-rbac-04-group-owner', 'GROUP_OWNER', 'Group Owner', 'System Group Owner', true, 'GROUP', 'ACTIVE', true, 'SYSTEM', now(), now(), 0)
                        ON CONFLICT (role_id) DO NOTHING
                        """);
        for (String code : List.of("GROUP_DIRECTORY", "GROUP_MANAGEMENT")) {
            String permId = "perm-" + code.toLowerCase();
            jdbc.update(
                    """
                            INSERT INTO authorization_schema.permissions
                                (permission_id, code, action, description, resource, service_code, permission_scope, status, created_at, updated_at)
                            VALUES (?, ?, 'MANAGE', ?, 'GROUP', 'GROUP', 'GROUP', 'ACTIVE', now(), now())
                            ON CONFLICT (code) DO NOTHING
                            """,
                    permId, code, code);
            jdbc.update("""
                    INSERT INTO authorization_schema.role_permissions_assignment
                        (role_permission_id, role_id, permission_id, active, created_by, created_at)
                    VALUES (?, 'iam-rbac-04-group-owner', ?, true, 'test-seed', now())
                    ON CONFLICT (role_id, permission_id) DO NOTHING
                    """, "rpa-" + code.toLowerCase(), jdbc.queryForObject(
                            "SELECT permission_id FROM authorization_schema.permissions WHERE code = ?",
                            String.class, code));
        }
    }

    private GroupSetupWizardRequest validRequest(String suffix, List<ActivitiesRequest> merchantActs,
            List<ActivitiesRequest> storeActs) {
        var profile = CreateMerchantRequest.builder()
                .displayName("Shop " + suffix)
                .legalName("Cong Ty TNHH " + suffix)
                .legalAddress("12 Nguyen Hue, Q1")
                .representativeName("Nguyen Van A")
                .phone("0912345678")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();
        var store = GroupOrganizationSetupRequest.OptionalStoreSetupRequest.builder()
                .storeName("Store " + suffix)
                .storeAddress("12 Nguyen Hue, Q1")
                .storePhone("0912345678")
                .storeType("PHYSICAL_STORE")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();
        var org = GroupOrganizationSetupRequest.builder()
                .merchantProfile(profile)
                .store(store)
                .businessActivities(merchantActs)
                .storeBusinessActivities(storeActs)
                .build();
        return new GroupSetupWizardRequest("Group " + suffix, "Asia/Ho_Chi_Minh", Set.of(Capability.SALES), org);
    }

    private long queryIndependentCount(String sql, Object... params) throws Exception {
        try (Connection conn = DriverManager.getConnection(PG_URL, PG_USER, PG_PASS);
                PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void assertZeroPartialData(String suffix, String subject, UUID key) throws Exception {
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM group_schema.business_groups WHERE name = ?", "Group " + suffix));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.merchant WHERE legal_name = ?", "Cong Ty TNHH " + suffix));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM store_schema.store WHERE store_name = ?", "Store " + suffix));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_iam_projection_intent WHERE request_key = ?", key));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM membership_schema.member_working_context w JOIN merchants_schema.merchant_membership m ON m.membership_id = w.member_id WHERE m.uuid = ?",
                subject));
    }

    private void track(String subject, UUID key, MerchantOperatorRegistrationService.GroupSetupResult res) {
        createdSubjects.add(subject);
        createdKeys.add(key);
        if (res != null) {
            createdGroupIds.add(res.groupId());
            createdMerchantIds.add(res.merchantId());
            createdStoreIds.add(res.storeId());
        }
    }

    @Test
    void sw01AndSw12_validSetupWithMultipleActivitiesCommitsAllAndRestoresWorkspace() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW01-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        authenticate(subject);
        var acts = List.of(
                new ActivitiesRequest(actIds.get(0), true),
                new ActivitiesRequest(actIds.get(1), false));
        var res = registrationService.registerGroupOwner(validRequest(suffix, acts, acts), key);
        track(subject, key, res);

        assertEquals(1L, queryIndependentCount("SELECT count(*) FROM group_schema.business_groups WHERE group_id = ?",
                res.groupId()));
        assertEquals(1L, queryIndependentCount("SELECT count(*) FROM merchants_schema.merchant WHERE merchant_id = ?",
                res.merchantId()));
        assertEquals(1L,
                queryIndependentCount("SELECT count(*) FROM store_schema.store WHERE store_id = ?", res.storeId()));
        assertEquals(2L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ?", res.storeId()));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ? AND is_primary = true",
                res.storeId()));
        assertEquals(2L,
                queryIndependentCount(
                        "SELECT count(*) FROM merchants_schema.merchant_business_activities WHERE merchant_id = ?",
                        res.merchantId()));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM membership_schema.member_working_context WHERE working_id = ? AND working_status = 'WORKING'",
                res.workingId()));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_iam_projection_intent WHERE request_key = ?", key));

        // SW-15: Đăng xuất và đăng nhập lại -> khôi phục WorkingContext hợp lệ
        SecurityContextHolder.clearContext();
        authenticate(subject);
        var restored = workingQueryApi.ownCurrentWorking();
        assertTrue(restored.isPresent());
        assertEquals(res.workingId(), restored.get().workingId());
        assertEquals(res.groupId(), restored.get().workingSpaceId());
        assertEquals("WORKING", restored.get().status());
    }

    @Test
    void sw02_merchantActivitiesFailureRollsBackAllData() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW02-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        authenticate(subject);
        var validStoreActs = List.of(new ActivitiesRequest(actIds.get(0), true));
        var invalidMerchantActs = List.of(new ActivitiesRequest("NON_EXISTENT_ACT_" + suffix, true));
        var req = validRequest(suffix, invalidMerchantActs, validStoreActs);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> registrationService.registerGroupOwner(req, key));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertZeroPartialData(suffix, subject, key);
    }

    @Test
    void sw03_storeActivitiesFailureRollsBackAllData() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW03-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        authenticate(subject);
        var validMerchantActs = List.of(new ActivitiesRequest(actIds.get(0), true));
        var twoPrimariesForStore = List.of(
                new ActivitiesRequest(actIds.get(0), true),
                new ActivitiesRequest(actIds.get(1), true));
        var req = validRequest(suffix, validMerchantActs, twoPrimariesForStore);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> registrationService.registerGroupOwner(req, key));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertZeroPartialData(suffix, subject, key);
    }

    @Test
    void sw04AndSw05_membershipOrWorkingContextFailureRollsBackAllData() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW04-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID firstKey = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(firstKey);

        authenticate(subject);
        var acts = List.of(new ActivitiesRequest(actIds.get(0), true));
        var firstRes = registrationService.registerGroupOwner(validRequest(suffix, acts, acts), firstKey);
        track(subject, firstKey, firstRes);

        // SW-05: User đã có WORKING context -> request mới với key khác bị từ chối
        // (403/409) và rollback Group/Merchant mới
        String secondSuffix = "SW05-" + UUID.randomUUID();
        UUID secondKey = UUID.randomUUID();
        createdKeys.add(secondKey);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> registrationService.registerGroupOwner(validRequest(secondSuffix, acts, acts), secondKey));
        assertTrue(ex.getStatus() == HttpStatus.CONFLICT || ex.getStatus() == HttpStatus.FORBIDDEN);
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM group_schema.business_groups WHERE name = ?", "Group " + secondSuffix));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.merchant WHERE legal_name = ?", "Cong Ty TNHH " + secondSuffix));
        assertEquals(0L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", secondKey));
    }

    @Test
    void sw06_constraintViolationAtFlushRollsBackAllEarlierInserts() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW06-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        authenticate(subject);
        var acts = List.of(new ActivitiesRequest(actIds.get(0), true));
        // taxCode vượt độ dài VARCHAR(50) trong DB -> Group đã saveAndFlush trước đó
        // phải bị rollback khi flush Merchant
        var profile = CreateMerchantRequest.builder()
                .displayName("Shop " + suffix)
                .legalName("Cong Ty TNHH " + suffix)
                .legalAddress("12 Nguyen Hue, Q1")
                .representativeName("Nguyen Van A")
                .taxCode("T".repeat(60))
                .phone("0912345678")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();
        var validStore = GroupOrganizationSetupRequest.OptionalStoreSetupRequest.builder()
                .storeName("Store " + suffix)
                .storeAddress("12 Nguyen Hue, Q1")
                .storePhone("0912345678")
                .storeType("PHYSICAL_STORE")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();
        var req = new GroupSetupWizardRequest("Group " + suffix, "Asia/Ho_Chi_Minh", Set.of(Capability.SALES),
                GroupOrganizationSetupRequest.builder()
                        .merchantProfile(profile)
                        .store(validStore)
                        .businessActivities(acts)
                        .storeBusinessActivities(acts)
                        .build());

        assertThrows(DataIntegrityViolationException.class,
                () -> registrationService.registerGroupOwner(req, key));
        assertZeroPartialData(suffix, subject, key);
    }

    @Test
    void sw07Sw08Sw09_retryAfterFailureThenReplayAndConflict() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW07-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        authenticate(subject);
        var badReq = validRequest(suffix, List.of(new ActivitiesRequest(actIds.get(0), true)),
                List.of(new ActivitiesRequest("BAD_ACT", true)));
        assertThrows(BusinessException.class, () -> registrationService.registerGroupOwner(badReq, key));
        assertZeroPartialData(suffix, subject, key);

        // SW-07: Retry với cùng Idempotency-Key sau khi transaction trước rollback ->
        // thành công
        var goodActs = List.of(new ActivitiesRequest(actIds.get(0), true));
        var goodReq = validRequest(suffix, goodActs, goodActs);
        var first = registrationService.registerGroupOwner(goodReq, key);
        track(subject, key, first);

        // SW-08: Replay cùng key và payload -> trả lại đúng ID cũ
        var replay = registrationService.registerGroupOwner(goodReq, key);
        assertEquals(first, replay);
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));

        // SW-09: Cùng key nhưng đổi payload -> 409 CONFLICT
        var modifiedReq = validRequest(suffix + "-MOD", goodActs, goodActs);
        BusinessException conflict = assertThrows(BusinessException.class,
                () -> registrationService.registerGroupOwner(modifiedReq, key));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatus());
    }

    @Test
    void sw10_concurrentRequestsSameIdempotencyKeyCreateSingleOrganization() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW10-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        createdSubjects.add(subject);
        createdKeys.add(key);

        var acts = List.of(new ActivitiesRequest(actIds.get(0), true));
        var req = validRequest(suffix, acts, acts);

        var pool = Executors.newFixedThreadPool(2);
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        Callable<MerchantOperatorRegistrationService.GroupSetupResult> task = () -> {
            authenticate(subject);
            try {
                ready.countDown();
                start.await();
                return registrationService.registerGroupOwner(req, key);
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
        try {
            Future<MerchantOperatorRegistrationService.GroupSetupResult> f1 = pool.submit(task);
            Future<MerchantOperatorRegistrationService.GroupSetupResult> f2 = pool.submit(task);
            ready.await();
            start.countDown();
            var r1 = f1.get();
            var r2 = f2.get();
            track(subject, key, r1);
            assertEquals(r1, r2);
            assertEquals(1L, queryIndependentCount(
                    "SELECT count(*) FROM group_schema.business_groups WHERE group_id = ?", r1.groupId()));
            assertEquals(1L, queryIndependentCount(
                    "SELECT count(*) FROM merchants_schema.group_setup_receipt WHERE request_key = ?", key));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void sw11Sw16_twoStoresCanShareSameActivityAndTenantsAreIsolated() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        var sharedAct = List.of(new ActivitiesRequest(actIds.get(0), true));

        String s1 = "SW11A-" + UUID.randomUUID();
        String sub1 = "sub-" + s1;
        UUID k1 = UUID.randomUUID();
        authenticate(sub1);
        var r1 = registrationService.registerGroupOwner(validRequest(s1, sharedAct, sharedAct), k1);
        track(sub1, k1, r1);

        String s2 = "SW11B-" + UUID.randomUUID();
        String sub2 = "sub-" + s2;
        UUID k2 = UUID.randomUUID();
        authenticate(sub2);
        var r2 = registrationService.registerGroupOwner(validRequest(s2, sharedAct, sharedAct), k2);
        track(sub2, k2, r2);

        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ? AND activities_id = ?",
                r1.storeId(), actIds.get(0)));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ? AND activities_id = ?",
                r2.storeId(), actIds.get(0)));

        // SW-16: Tenant isolation — sub1 chỉ thấy workspace của group r1
        authenticate(sub1);
        var w1 = workingQueryApi.ownCurrentWorking().orElseThrow();
        assertEquals(r1.groupId(), w1.workingSpaceId());
        assertFalse(r2.groupId().equals(w1.workingSpaceId()));
    }

    @Test
    void sw13Sw14_duplicateStoreActivityRejectedAndConcurrentPrimaryEnforced() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        String suffix = "SW13-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        authenticate(subject);
        var initialAct = List.of(new ActivitiesRequest(actIds.get(0), false));
        var res = registrationService.registerGroupOwner(validRequest(suffix, initialAct, initialAct), key);
        track(subject, key, res);

        // SW-13a: Trùng activitiesId trong cùng request -> 409 CONFLICT
        assertThrows(BusinessException.class, () -> storeActivityApi.matchStoreWithActivities(
                List.of(new ActivitiesRequest(actIds.get(1), false), new ActivitiesRequest(actIds.get(1), false)),
                res.storeId()));

        // SW-13b: Gán lại cặp đã tồn tại -> idempotent, không tạo trùng
        assertTrue(storeActivityApi.matchStoreWithActivities(
                List.of(new ActivitiesRequest(actIds.get(0), false)), res.storeId()));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ? AND activities_id = ?",
                res.storeId(), actIds.get(0)));

        // SW-14: Concurrent Primary Activity assignment -> chỉ tối đa 1 primary được
        // ghi nhận nhờ V5_67
        if (actIds.size() >= 3) {
            var pool = Executors.newFixedThreadPool(2);
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            Callable<Boolean> p1 = () -> {
                ready.countDown();
                start.await();
                return storeActivityApi.matchStoreWithActivities(
                        List.of(new ActivitiesRequest(actIds.get(1), true)), res.storeId());
            };
            Callable<Boolean> p2 = () -> {
                ready.countDown();
                start.await();
                return storeActivityApi.matchStoreWithActivities(
                        List.of(new ActivitiesRequest(actIds.get(2), true)), res.storeId());
            };
            try {
                Future<Boolean> f1 = pool.submit(p1);
                Future<Boolean> f2 = pool.submit(p2);
                ready.await();
                start.countDown();
                int successes = 0;
                for (Future<Boolean> f : List.of(f1, f2)) {
                    try {
                        if (Boolean.TRUE.equals(f.get())) {
                            successes++;
                        }
                    } catch (Exception ignored) {
                        // Một thread có thể fail bởi check hoặc unique index V5_67
                    }
                }
                assertTrue(successes <= 1);
                assertTrue(queryIndependentCount(
                        "SELECT count(*) FROM merchants_schema.store_business_activities WHERE store_id = ? AND is_primary = true",
                        res.storeId()) <= 1L);
            } finally {
                pool.shutdownNow();
            }
        }
    }

    @Test
    void groupOwnerCanCreateAdditionalStoreWithoutStoreScopeDenied() throws Exception {
        List<String> actIds = fetchTwoActivityIds();
        // Đảm bảo role GROUP_OWNER có permission STORE_MANAGEMENT (scope MERCHANT) như trên QA DB
        jdbc.update("""
                INSERT INTO authorization_schema.permissions
                    (permission_id, code, action, description, resource, service_code, permission_scope, status, created_at, updated_at)
                VALUES ('perm-store_management', 'STORE_MANAGEMENT', 'MANAGE', 'STORE_MANAGEMENT', 'STORE', 'POSADVANCE', 'MERCHANT', 'ACTIVE', now(), now())
                ON CONFLICT (code) DO NOTHING
                """);
        String storeMgmtPermId = jdbc.queryForObject(
                "SELECT permission_id FROM authorization_schema.permissions WHERE code = 'STORE_MANAGEMENT'",
                String.class);
        jdbc.update("""
                INSERT INTO authorization_schema.role_permissions_assignment
                    (role_permission_id, role_id, permission_id, active, created_by, created_at)
                VALUES ('rpa-store_management', 'iam-rbac-04-group-owner', ?, true, 'test-seed', now())
                ON CONFLICT (role_id, permission_id) DO NOTHING
                """, storeMgmtPermId);

        String suffix = "STCREATE-" + UUID.randomUUID();
        String subject = "sub-" + suffix;
        UUID key = UUID.randomUUID();
        authenticate(subject);
        var acts = List.of(new ActivitiesRequest(actIds.get(0), true));
        var setupRes = registrationService.registerGroupOwner(validRequest(suffix, acts, acts), key);
        track(subject, key, setupRes);

        MockHttpServletRequest httpReq = new MockHttpServletRequest("POST", "/api/v1/stores");
        httpReq.addHeader("X-Merchant-Id", setupRes.merchantId());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(httpReq));

        var createReq = StoreCreateRequest.builder()
                .storeCode("ST-" + suffix.substring(0, 12))
                .storeName("Chi Nhanh 2 " + suffix)
                .storeAddress("45 Le Loi, Q1")
                .storePhone("0987654321")
                .storeType("PHYSICAL_STORE")
                .timeZoneId("Asia/Ho_Chi_Minh")
                .build();

        assertTrue(authorizationApi.author("STORE_MANAGEMENT", "STORE", null, null, subject).isAllowed());
        String memberId = workingQueryApi.ownCurrentWorking().orElseThrow().memberId();
        var created = storeWriteApi.createStore(createReq, setupRes.merchantId(), memberId);
        assertNotNull(created);
        String newStoreId = created.storeId();
        assertNotNull(newStoreId);
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM store_schema.store WHERE store_id = ?", newStoreId));
        assertEquals(1L, queryIndependentCount(
                "SELECT count(*) FROM merchants_schema.merchant_store_assignments WHERE merchant_id = ? AND store_id = ? AND status = 'ACTIVE'",
                setupRes.merchantId(), newStoreId));
    }
    @Test
    void groupOwnerInvitationAndDirectoryRespectSelectedBranch() {
        var activities = List.of(new ActivitiesRequest(fetchTwoActivityIds().getFirst(), true));
        String owner = "inv-owner-" + UUID.randomUUID();
        authenticate(owner);
        var own = registrationService.registerGroupOwner(validRequest(owner, activities, activities), UUID.randomUUID());
        String outsider = "inv-other-" + UUID.randomUUID();
        authenticate(outsider);
        var other = registrationService.registerGroupOwner(validRequest(outsider, activities, activities), UUID.randomUUID());
        insertStaffInvitation("invite-" + owner, own.merchantId());
        insertStaffInvitation("invite-" + outsider, other.merchantId());

        String ownRole = insertStoreRole(own.groupId());
        String foreignRole = insertStoreRole(other.groupId());
        String merchantStaff = insertDirectoryStaff("MERCHANT", own.merchantId(), ownRole);
        String storeStaff = insertDirectoryStaff("STORE", own.storeId(), ownRole);
        insertDirectoryStaff("STORE", other.storeId(), foreignRole);

        authenticate(owner);
        selectMerchant(own.merchantId());
        var page = PageRequest.of(0, 1);
        assertEquals(List.of("invite-" + owner), staffInvitationController.list(0, 1)
                .map(invitation -> invitation.invitationId()).getContent());
        assertEquals(1, staffInvitationController.list(0, 1).getTotalElements());
        var merchantDirectory = workingQueryApi.directory("MERCHANT", own.merchantId(), null, "Fixture", page);
        assertEquals(1, merchantDirectory.getTotalElements());
        assertEquals(merchantStaff, merchantDirectory.getContent().getFirst().work().memberId());
        var storeDirectory = workingQueryApi.directory("STORE", own.storeId(), null, "Fixture", page);
        assertEquals(1, storeDirectory.getTotalElements());
        assertEquals(storeStaff, storeDirectory.getContent().getFirst().work().memberId());
        assertEquals(ownRole, storeDirectory.getContent().getFirst().work().roleId());
        assertEquals("ACTIVE", storeDirectory.getContent().getFirst().memberStatus());

        String recipient = UUID.randomUUID().toString();
        String recipientEmail = recipient + "@posadvance.test";
        var candidates = staffInvitationController.roleCandidates("STORE", own.storeId());
        assertEquals("Asia/Ho_Chi_Minh", candidates.timeZoneId());
        assertTrue(candidates.roles().stream().anyMatch(role -> ownRole.equals(role.roleId())));
        assertTrue(candidates.roles().stream().allMatch(role -> "STORE".equals(role.roleScope())));
        assertFalse(candidates.roles().stream().anyMatch(role -> foreignRole.equals(role.roleId())));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> staffInvitationController.roleCandidates("STORE", other.storeId())).getStatus());

        var request = new CreateStoreInvitationRequest("An", "Nguyen", recipientEmail,
                Set.of(ownRole), LocalDate.now(), null, "Asia/Ho_Chi_Minh");
        var draft = storeInvitationController.createDraft(own.storeId(), request);
        assertEquals(own.storeId(), draft.storeId());
        assertEquals("DRAFT", draft.status());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> storeInvitationController.createDraft(other.storeId(), request)).getStatus());
        var foreignRoleRequest = new CreateStoreInvitationRequest("An", "Nguyen", recipientEmail,
                Set.of(foreignRole), LocalDate.now(), null, "Asia/Ho_Chi_Minh");
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> storeInvitationController.createDraft(own.storeId(), foreignRoleRequest)).getStatus());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> workingQueryApi.directory("STORE", other.storeId(), null, null, page)).getStatus());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> workingQueryApi.directory("MERCHANT", other.merchantId(), null, null, page)).getStatus());

        selectMerchant(other.merchantId());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> staffInvitationController.list(0, 1)).getStatus());

        selectMerchant(own.merchantId());
        var revoked = staffInvitationController.revoke("invite-" + owner, 0L);
        assertEquals("REVOKED", revoked.status());
        var issued = storeInvitationController.sendDraft(own.storeId(), draft.draftId(), draft.version());
        assertEquals("PENDING", issued.status());
        String generation = jdbc.queryForObject(
                "SELECT generation FROM membership_schema.invitation WHERE invitation_id = ?", String.class, issued.id());
        String token = invitationTokens.deliveryToken(issued.id(), generation);
        RequestContextHolder.resetRequestAttributes();

        authenticate("unrelated-recipient");
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> invitationLifecycle.acceptStore(issued.id(), token)).getStatus());

        // Fixture xác minh email; Core vẫn kiểm tra token, bằng chứng phê duyệt và ghi WorkingContext thật.
        authenticate(recipient);
        jdbc.update("UPDATE membership_schema.invitation SET expires_at = now() - interval '1 day' WHERE invitation_id = ?", issued.id());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BusinessException.class,
                () -> invitationLifecycle.acceptStore(issued.id(), token)).getStatus());
        jdbc.update("UPDATE membership_schema.invitation SET expires_at = ? WHERE invitation_id = ?",
                java.sql.Timestamp.from(issued.expiresAt()), issued.id());
        var accepted = invitationLifecycle.acceptStore(issued.id(), token);
        assertEquals("ACCEPTED", accepted.status());
        assertEquals(accepted.acceptedMembershipId(),
                invitationLifecycle.acceptStore(issued.id(), token).acceptedMembershipId());
        assertEquals(1L, jdbc.queryForObject("""
                SELECT count(*) FROM membership_schema.member_working_context
                WHERE member_id = ? AND working_space_id = ? AND role_id = ?
                """, Long.class, accepted.acceptedMembershipId(), own.storeId(), ownRole));

        selectMerchant(own.merchantId());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> storeInvitationController.list(own.storeId(), 0, 1)).getStatus());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(BusinessException.class,
                () -> staffInvitationController.roleCandidates("STORE", own.storeId())).getStatus());
    }

    @Test
    void merchantOwnerWithExplicitPermissionsListsAndRevokesOwnInvitation() {
        var activities = List.of(new ActivitiesRequest(fetchTwoActivityIds().getFirst(), true));
        String groupOwner = UUID.randomUUID().toString();
        authenticate(groupOwner);
        var group = registrationService.registerGroupOwner(validRequest(groupOwner, activities, activities),
                UUID.randomUUID());
        String roleId = insertRole(group.groupId(), "MERCHANT", List.of("MEMBERSHIP_DIRECTORY", "MEMBERSHIP_INVITATION"));
        String member = insertDirectoryStaff("MERCHANT", group.merchantId(), roleId);
        jdbc.update("UPDATE membership_schema.member_working_context SET member_type = 'OWNER' WHERE member_id = ?",
                member);
        String invitationId = "merchant-owner-invite-" + UUID.randomUUID();
        insertStaffInvitation(invitationId, group.merchantId());

        authenticate(member);
        selectMerchant(group.merchantId());
        assertEquals(List.of(invitationId), staffInvitationController.list(0, 1)
                .map(invitation -> invitation.invitationId()).getContent());
        assertEquals("REVOKED", staffInvitationController.revoke(invitationId, 0L).status());
    }

    private String insertStoreRole(String groupId) {
        return insertRole(groupId, "STORE", List.of("POS_OPERATION"));
    }

    private String insertRole(String groupId, String scope, List<String> permissions) {
        String id = "test-role-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO authorization_schema.business_roles
                    (role_id, code, name, description, is_system_role, role_scope, status, initial_role, owner_scope, owner_id,
                     created_at, updated_at, version)
                VALUES (?, ?, 'Scoped staff fixture', 'Scoped invitation fixture', false, ?, 'ACTIVE', false, 'GROUP', ?, now(), now(), 0)
                """, id, id, scope, groupId);
        for (String permission : permissions) {
            jdbc.update("""
                    INSERT INTO authorization_schema.role_permissions_assignment
                        (role_permission_id, role_id, permission_id, active, created_by, created_at)
                    SELECT ?, ?, permission_id, true, 'test-seed', now()
                    FROM authorization_schema.permissions WHERE code = ?
                    """, UUID.randomUUID().toString(), id, permission);
        }
        return id;
    }

    private String insertDirectoryStaff(String scope, String spaceId, String roleId) {
        String id = "directory-fixture-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO membership_schema.membership
                    (membership_id, subject, email, first_name, last_name, full_name, status, version,
                     created_at, updated_at)
                VALUES (?, ?, ?, 'An', 'Nguyen', 'Fixture An Nguyen', 'ACTIVE', 0, now(), now())
                """, id, id, id + "@example.test");
        jdbc.update("""
                INSERT INTO membership_schema.member_working_context
                    (working_id, member_id, working_space_id, working_scope, member_type, role_id, working_start,
                     time_zone_id, working_status, created_by, created_at, version)
                VALUES (?, ?, ?, ?, 'STAFF', ?, current_date, 'Asia/Ho_Chi_Minh', 'WORKING', 'fixture', now(), 0)
                """, id, id, spaceId, scope, roleId);
        return id;
    }

    private void selectMerchant(String merchantId) {
        var request = new MockHttpServletRequest("GET", "/api/v1/staff-invitations");
        request.addHeader("X-Merchant-Id", merchantId);
        request.addHeader("Idempotency-Key", UUID.randomUUID().toString());
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private void insertStaffInvitation(String invitationId, String merchantId) {
        jdbc.update("""
                INSERT INTO membership_schema.invitation (invitation_id, target_id, target_domain, invited_by_domain,
                    membership_type, issuer_subject, email, first_name, last_name, role_proposal,
                    store_scope_proposal, status, token_hash, generation, expires_at, invited_by,
                    working_scope, version)
                VALUES (?, ?, 'MERCHANT', 'GROUP', 'MERCHANT_STAFF', 'fixture', 'recipient@example.test',
                    'An', 'Nguyen', '{}'::jsonb, '[]'::jsonb, 'PENDING', repeat('0', 64),
                    'fixture', now() + interval '1 day', 'fixture', 'MERCHANT', 0)
                """, invitationId, merchantId);
    }

}
