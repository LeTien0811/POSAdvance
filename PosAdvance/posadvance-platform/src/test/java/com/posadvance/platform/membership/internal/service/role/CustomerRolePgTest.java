package com.posadvance.platform.membership.internal.service.role;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Commit 5 — integration PostgreSQL thật cho customer role: migration
 * V5_133 (seed MEMBER_ROLE_*, khóa đường vòng ROLE_MANAGEMENT REDELEGABLE,
 * seed V2_MERCHANT_OWNER, grant Owner ACTIVE, chạy lại idempotent), unique
 * mã role khi tạo đồng thời, optimistic version khi sửa đồng thời, và
 * dependency/holder count của MemberRoleImpactApiImpl (kể cả guard IN rỗng
 * trên DB thật). Schema tối thiểu đúng cột migration/SQL chạm tới.
 *
 * <p>Dùng chung biến môi trường MB01_PG_* như các PgTest MB; thiếu thì skip.
 */
class CustomerRolePgTest {

    private static String adminUrl;
    private static String user;
    private static String password;

    @BeforeAll
    static void requirePostgres() {
        adminUrl = System.getenv("MB01_PG_ADMIN_URL");
        user = System.getenv("MB01_PG_USER");
        password = System.getenv("MB01_PG_PASSWORD");
        Assumptions.assumeTrue(adminUrl != null && user != null && password != null,
                "Thiếu MB01_PG_ADMIN_URL/MB01_PG_USER/MB01_PG_PASSWORD");
    }

    private interface DbWork {
        void run(JdbcTemplate jdbc) throws Exception;
    }

    private void withTempDb(DbWork work) throws Exception {
        String db = "customerrole5_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
            c.createStatement().execute("CREATE DATABASE " + db);
        }
        String url = adminUrl.substring(0, adminUrl.lastIndexOf('/') + 1) + db;
        try {
            JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
            createSchema(jdbc);
            work.run(jdbc);
        } finally {
            try (Connection c = DriverManager.getConnection(adminUrl, user, password)) {
                c.createStatement().execute(
                        "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '"
                                + db + "'");
                c.createStatement().execute("DROP DATABASE IF EXISTS " + db);
            }
        }
    }

    private void createSchema(JdbcTemplate jdbc) {
        jdbc.execute("CREATE SCHEMA authorization_schema");
        jdbc.execute("CREATE SCHEMA membership_schema");
        jdbc.execute("""
                CREATE TABLE authorization_schema.business_roles (
                    role_id text PRIMARY KEY, code text NOT NULL UNIQUE, name text NOT NULL,
                    description text NOT NULL, role_scope text, owner_scope text, owner_id text,
                    created_scope text, created_space_id text, merchant_id text,
                    initial_role boolean NOT NULL DEFAULT false, status text NOT NULL,
                    is_system_role boolean NOT NULL DEFAULT false,
                    system_assignable boolean NOT NULL DEFAULT false,
                    version bigint NOT NULL DEFAULT 0,
                    created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz)
                """);
        jdbc.execute("""
                CREATE TABLE authorization_schema.permissions (
                    permission_id text PRIMARY KEY, code text NOT NULL UNIQUE, resource text,
                    action text, service_code text, description text, status text NOT NULL,
                    permission_scope text, delegable boolean, grant_classification text,
                    created_at timestamptz, updated_at timestamptz)
                """);
        jdbc.execute("""
                CREATE TABLE authorization_schema.role_permissions_assignment (
                    role_permission_id text PRIMARY KEY, role_id text NOT NULL,
                    permission_id text NOT NULL, active boolean NOT NULL DEFAULT true,
                    created_at timestamptz, created_by text,
                    UNIQUE (role_id, permission_id))
                """);
        jdbc.execute("CREATE TABLE authorization_schema.role_permissions (role_id text)");
        jdbc.execute("CREATE TABLE authorization_schema.membership_roles (role_id text)");
        jdbc.execute(
                "CREATE TABLE authorization_schema.merchant_roles_assignment (role_id text)");
        jdbc.execute("""
                CREATE TABLE membership_schema.membership (
                    membership_id text PRIMARY KEY, subject text NOT NULL)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.member_working_context (
                    working_id text PRIMARY KEY, member_id text NOT NULL, role_id text,
                    working_scope text, working_space_id text, working_status text,
                    legacy_merchant_assignment_id text)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.membership_roles_assignment (
                    membership_id text, role_id text, status text, revoked_at timestamptz,
                    work_assignment_id text, work_assignment_domain text)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.invitation (
                    role_proposal jsonb, status text, expires_at timestamptz)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.invitation_draft (
                    payload jsonb, status text)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.group_invitation (
                    role_id text, status text, expires_at timestamptz)
                """);
        jdbc.execute("""
                CREATE TABLE membership_schema.member_working_renewal (
                    role_id text, status text)
                """);
        // Schema audit toi thieu dung trang thai truoc V5_134: merchant_id
        // NOT NULL (V5_13), group_id da co (V5_37).
        jdbc.execute("""
                CREATE TABLE authorization_schema.role_change_audit (
                    audit_id text PRIMARY KEY, merchant_id text NOT NULL,
                    group_id text, actor_membership_id text, action text NOT NULL,
                    before_state jsonb NOT NULL DEFAULT '{}',
                    after_state jsonb NOT NULL DEFAULT '{}',
                    correlation_id text NOT NULL,
                    created_at timestamptz NOT NULL DEFAULT now())
                """);
    }

    private void runMigrationV5133(JdbcTemplate jdbc) throws Exception {
        try (InputStream in = getClass().getResourceAsStream(
                "/db/migration/V5_133__member_role_permissions_and_merchant_owner_seed.sql")) {
            jdbc.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private void runMigrationV5134(JdbcTemplate jdbc) throws Exception {
        try (InputStream in = getClass().getResourceAsStream(
                "/db/migration/V5_134__role_audit_group_scope_merchant_nullable.sql")) {
            jdbc.execute(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private long count(JdbcTemplate jdbc, String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    @Test
    void v5133SeedsMemberRolePermissionsLocksLegacyBypassAndIsIdempotent() throws Exception {
        withTempDb(jdbc -> {
            // GROUP_OWNER bootstrap + ROLE_MANAGEMENT cũ đã bị nâng REDELEGABLE
            // ở DB đích: migration phải hạ xuống PROTECTED, không để lách trần.
            jdbc.update("""
                    INSERT INTO authorization_schema.business_roles
                        (role_id, code, name, description, role_scope, owner_scope,
                         initial_role, status)
                    VALUES ('group-owner', 'GROUP_OWNER', 'Chủ Group', 'Owner', 'GROUP',
                            'SYSTEM', true, 'ACTIVE')
                    """);
            jdbc.update("""
                    INSERT INTO authorization_schema.permissions
                        (permission_id, code, resource, action, status, permission_scope,
                         delegable, grant_classification)
                    VALUES ('legacy-role-management', 'ROLE_MANAGEMENT', 'ROLE', 'MANAGEMENT',
                            'ACTIVE', 'BUSINESS', true, 'REDELEGABLE')
                    """);

            runMigrationV5133(jdbc);
            runMigrationV5133(jdbc);

            assertEquals("REDELEGABLE", jdbc.queryForObject("""
                    SELECT grant_classification FROM authorization_schema.permissions
                    WHERE code = 'MEMBER_ROLE_READ' AND permission_scope = 'BUSINESS'
                      AND status = 'ACTIVE'
                    """, String.class));
            assertEquals("PROTECTED", jdbc.queryForObject("""
                    SELECT grant_classification FROM authorization_schema.permissions
                    WHERE code = 'MEMBER_ROLE_MANAGE' AND permission_scope = 'BUSINESS'
                      AND status = 'ACTIVE'
                    """, String.class));
            assertEquals("PROTECTED", jdbc.queryForObject("""
                    SELECT grant_classification FROM authorization_schema.permissions
                    WHERE code = 'ROLE_MANAGEMENT'
                    """, String.class));
            // V2_MERCHANT_OWNER được seed đúng hợp đồng runtime, không trùng lặp
            // khi chạy lại migration.
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM authorization_schema.business_roles
                    WHERE code = 'V2_MERCHANT_OWNER' AND role_scope = 'MERCHANT'
                      AND owner_scope = 'SYSTEM' AND owner_id IS NULL
                      AND initial_role = true AND status = 'ACTIVE'
                    """));
            // Cả hai Owner giữ grant MEMBER_ROLE_* ACTIVE (2 role x 2 mã).
            assertEquals(4, count(jdbc, """
                    SELECT count(*) FROM authorization_schema.business_roles r
                    JOIN authorization_schema.permissions p
                      ON p.code IN ('MEMBER_ROLE_READ', 'MEMBER_ROLE_MANAGE')
                    JOIN authorization_schema.role_permissions_assignment a
                      ON a.role_id = r.role_id AND a.permission_id = p.permission_id
                     AND a.active = true
                    WHERE r.code IN ('GROUP_OWNER', 'V2_MERCHANT_OWNER')
                    """));
        });
    }

    @Test
    void concurrentDuplicateRoleCodeOnlyOneInsertWins() throws Exception {
        withTempDb(jdbc -> {
            var executor = Executors.newFixedThreadPool(2);
            var start = new CountDownLatch(1);
            var successes = new AtomicInteger();
            var duplicates = new AtomicInteger();
            try {
                for (String roleId : List.of("race-1", "race-2")) {
                    executor.submit(() -> {
                        try {
                            start.await();
                            jdbc.update("""
                                    INSERT INTO authorization_schema.business_roles
                                        (role_id, code, name, description, role_scope,
                                         owner_scope, owner_id, status)
                                    VALUES (?, 'TRUNG_MA', 'Role', 'Mô tả', 'STORE',
                                            'GROUP', 'g1', 'ACTIVE')
                                    """, roleId);
                            successes.incrementAndGet();
                        } catch (DuplicateKeyException expected) {
                            duplicates.incrementAndGet();
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
                }
                start.countDown();
                executor.shutdown();
                assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
            } finally {
                executor.shutdownNow();
            }
            assertEquals(1, successes.get());
            assertEquals(1, duplicates.get());
            assertEquals(1, count(jdbc,
                    "SELECT count(*) FROM authorization_schema.business_roles WHERE code = 'TRUNG_MA'"));
        });
    }

    @Test
    void concurrentEditWithSameExpectedVersionOnlyOneUpdateWins() throws Exception {
        withTempDb(jdbc -> {
            jdbc.update("""
                    INSERT INTO authorization_schema.business_roles
                        (role_id, code, name, description, role_scope, owner_scope,
                         owner_id, status, version)
                    VALUES ('r-edit', 'EDIT_RACE', 'Role', 'Mô tả', 'STORE', 'GROUP', 'g1',
                            'ACTIVE', 3)
                    """);
            var executor = Executors.newFixedThreadPool(2);
            var start = new CountDownLatch(1);
            var rowCounts = java.util.Collections.synchronizedList(new java.util.ArrayList<Integer>());
            try {
                for (String name : List.of("Người sửa 1", "Người sửa 2")) {
                    executor.submit(() -> {
                        try {
                            start.await();
                            rowCounts.add(jdbc.update("""
                                    UPDATE authorization_schema.business_roles
                                    SET name = ?, version = version + 1
                                    WHERE role_id = 'r-edit' AND version = 3
                                    """, name));
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    });
                }
                start.countDown();
                executor.shutdown();
                assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));
            } finally {
                executor.shutdownNow();
            }
            // Người lưu sau thấy 0 dòng khớp expectedVersion -> service trả
            // 409 ROLE_VERSION_CONFLICT thay vì ghi đè.
            rowCounts.sort(Integer::compareTo);
            assertEquals(List.of(0, 1), rowCounts);
            assertEquals(4L, jdbc.queryForObject(
                    "SELECT version FROM authorization_schema.business_roles WHERE role_id = 'r-edit'",
                    Long.class));
        });
    }

    @Test
    void retirementDependenciesAndHolderIsolationOnRealPostgres() throws Exception {
        withTempDb(jdbc -> {
            jdbc.update("INSERT INTO membership_schema.membership VALUES ('member-1', 'sub-1')");
            jdbc.update("INSERT INTO membership_schema.membership VALUES ('member-2', 'sub-2')");
            // Holder trong context Merchant m1 và holder Store s2 ngoài context.
            jdbc.update("""
                    INSERT INTO membership_schema.member_working_context
                        (working_id, member_id, role_id, working_scope, working_space_id,
                         working_status)
                    VALUES ('w1', 'member-1', 'role-held', 'MERCHANT', 'm1', 'WORKING'),
                           ('w2', 'member-2', 'role-held', 'STORE', 's2', 'PENDING'),
                           ('w3', 'member-1', 'role-other', 'MERCHANT', 'm1', 'WORKING'),
                           ('w4', 'member-1', 'role-held', 'MERCHANT', 'm1', 'TERMINATED')
                    """);
            jdbc.update("""
                    INSERT INTO membership_schema.group_invitation (role_id, status, expires_at)
                    VALUES ('role-held', 'PENDING', now() + interval '1 day'),
                           ('role-held', 'PENDING', now() - interval '1 day')
                    """);
            jdbc.update("""
                    INSERT INTO membership_schema.invitation (role_proposal, status, expires_at)
                    VALUES ('{"role-held": 1}'::jsonb, 'PENDING', now() + interval '1 day')
                    """);
            jdbc.update("""
                    INSERT INTO membership_schema.invitation_draft (payload, status)
                    VALUES ('{"roleIds": {"role-held": 1}}'::jsonb, 'DRAFT')
                    """);
            jdbc.update("""
                    INSERT INTO membership_schema.member_working_renewal (role_id, status)
                    VALUES ('role-held', 'PENDING_APPROVAL'), ('role-held', 'APPLIED')
                    """);
            jdbc.update("""
                    INSERT INTO membership_schema.membership_roles_assignment
                        (membership_id, role_id, status, work_assignment_id,
                         work_assignment_domain)
                    VALUES ('member-2', 'role-held', 'ACTIVE', 'legacy-1', 'MERCHANT')
                    """);

            var impact = new MemberRoleImpactApiImpl(jdbc);
            var deps = impact.countRetirementDependencies("role-held");
            assertEquals(2, deps.working());
            // Lời mời Group còn hạn + lời mời Merchant + draft; lời mời hết hạn
            // không tính.
            assertEquals(3, deps.invitations());
            assertEquals(1, deps.renewals());
            assertEquals(1, deps.legacyLinks());
            assertTrue(deps.hasAny());

            // Holder count giới hạn theo không gian context: Merchant m1 chỉ
            // thấy holder của mình, không lộ holder Store s2.
            assertEquals(1L, impact.countHoldersInSpaces(List.of("role-held"), List.of(),
                    List.of("m1"), List.of("s1")).get("role-held"));
            assertEquals(1L, impact.countHoldersInSpaces(List.of("role-held"), List.of(),
                    List.of(), List.of("s2")).get("role-held"));
            // Guard IN rỗng trên DB thật: không lỗi cú pháp, trả map rỗng.
            assertTrue(impact.countHoldersInSpaces(List.of(), List.of("g1"), List.of(), List.of())
                    .isEmpty());
            assertTrue(impact.countHoldersInSpaces(List.of("role-held"), List.of(), List.of(),
                    List.of()).isEmpty());

            var uses = impact.currentWorkingRoleUses("role-held");
            assertEquals(List.of("w1", "w2"),
                    uses.stream().map(use -> use.workingId()).toList());
        });
    }
    @Test
    void v5134AllowsGroupRoleAuditWithoutMerchantButRequiresScope() throws Exception {
        withTempDb(jdbc -> {
            runMigrationV5134(jdbc);
            // Chay lai khong loi (constraint da ton tai thi bo qua).
            runMigrationV5134(jdbc);

            // Tao role tai WorkingContext GROUP: merchant_id NULL, group_id
            // la pham vi to chuc dung nghia.
            jdbc.update("""
                    INSERT INTO authorization_schema.role_change_audit
                        (audit_id, merchant_id, group_id, actor_membership_id,
                         action, correlation_id)
                    VALUES ('audit-group', NULL, 'g1', 'member-1',
                            'ROLE_CREATE', 'corr-group')
                    """);
            assertEquals(1, count(jdbc, """
                    SELECT count(*) FROM authorization_schema.role_change_audit
                    WHERE audit_id = 'audit-group' AND merchant_id IS NULL
                      AND group_id = 'g1'
                    """));

            // Audit Merchant cu van ghi merchant_id nhu truoc.
            jdbc.update("""
                    INSERT INTO authorization_schema.role_change_audit
                        (audit_id, merchant_id, group_id, actor_membership_id,
                         action, correlation_id)
                    VALUES ('audit-merchant', 'm1', 'g1', 'member-1',
                            'ROLE_CREATE', 'corr-merchant')
                    """);

            // Khong pham vi to chuc nao thi van bi chan.
            assertThrows(Exception.class, () -> jdbc.update("""
                    INSERT INTO authorization_schema.role_change_audit
                        (audit_id, merchant_id, group_id, actor_membership_id,
                         action, correlation_id)
                    VALUES ('audit-no-scope', NULL, NULL, 'member-1',
                            'ROLE_CREATE', 'corr-no-scope')
                    """));
        });
    }

}
