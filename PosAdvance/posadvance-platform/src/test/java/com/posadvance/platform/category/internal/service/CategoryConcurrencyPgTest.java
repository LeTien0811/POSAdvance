package com.posadvance.platform.category.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Commit 7/7 Category đợt 1: concurrency mục 7 kế hoạch trên
 * PostgreSQL QA local, theo mẫu CategoryOwnerMigrationPgTest:
 * credential từ env QA_CORE_DB_USER/QA_CORE_DB_PASSWORD, thiếu
 * env/DB thì tự skip (không PASS giả). Dữ liệu kiểm chứng dùng mã/id
 * ngẫu nhiên và bị xóa ở cuối mỗi test.
 *
 * <p>Chứng minh: nhiều transaction cùng FOR SHARE một Category
 * SYSTEM không xếp hàng lẫn nhau (validate chọn Category khi tạo
 * Product), FOR UPDATE (sửa/ngưng) bị chặn khi FOR SHARE đang giữ
 * nên race ngưng-vs-gắn-Product không chen giữa, hai transaction
 * khóa hai Category theo categoryId tăng dần (replace hai chiều)
 * không deadlock AB-BA, trùng mã không phân biệt hoa/thường bị
 * partial unique V5_137 chặn ở DB (service map sang 409, không 500).
 * Test source phía Muse NOT_RUN; Owner chạy sau khi Core restart để
 * Flyway áp V5_137: đặt QA_CORE_DB_PASSWORD rồi
 * mvn -Dtest=CategoryConcurrencyPgTest test</p>
 */
class CategoryConcurrencyPgTest {
    private static String url;
    private static String user;
    private static String password;
    private static final List<String> CREATED_IDS =
            java.util.Collections.synchronizedList(new ArrayList<>());

    @BeforeAll
    static void checkPgAvailable() {
        url = System.getenv().getOrDefault("QA_CORE_DB_URL",
                "jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02");
        user = System.getenv("QA_CORE_DB_USER");
        password = System.getenv("QA_CORE_DB_PASSWORD");
        Assumptions.assumeTrue(user != null && password != null,
                "QA_CORE_DB_USER/QA_CORE_DB_PASSWORD chưa đặt, bỏ qua Pg concurrency test");
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 55432), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "QA Postgres 127.0.0.1:55432 not reachable");
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (user == null || password == null || CREATED_IDS.isEmpty()) {
            return;
        }
        try (Connection c = DriverManager.getConnection(url, user, password);
                PreparedStatement ps = c.prepareStatement(
                        "DELETE FROM category_schema.categories WHERE category_id = ?")) {
            for (String id : CREATED_IDS) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        }
    }

    private String insertCommittedCategory(String code, boolean initial,
            String ownerMerchantId) throws Exception {
        String id = UUID.randomUUID().toString();
        try (Connection c = DriverManager.getConnection(url, user, password);
                PreparedStatement ps = c.prepareStatement("""
                        INSERT INTO category_schema.categories
                          (category_id, code, name, status, sort_order,
                           initial_category, owner_merchant_id,
                           created_at, updated_at, version)
                        VALUES (?, ?, 'Pg concurrency', 'ACTIVE', 0, ?, ?,
                                now(), now(), 0)""")) {
            ps.setString(1, id);
            ps.setString(2, code);
            ps.setBoolean(3, initial);
            ps.setString(4, ownerMerchantId);
            ps.executeUpdate();
        }
        CREATED_IDS.add(id);
        return id;
    }

    private void lock(Connection c, String categoryId, String mode) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT category_id FROM category_schema.categories "
                        + "WHERE category_id = ? FOR " + mode)) {
            ps.setString(1, categoryId);
            ps.executeQuery().close();
        }
    }

    @Test
    void manyForShareHoldersDoNotQueueAndForUpdateWaits() throws Exception {
        String id = insertCommittedCategory(
                "SYS_PG" + UUID.randomUUID().toString().substring(0, 8), true, null);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            CountDownLatch sharesHeld = new CountDownLatch(2);
            CountDownLatch release = new CountDownLatch(1);
            List<Future<?>> shares = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                shares.add(pool.submit(() -> {
                    try (Connection c = DriverManager.getConnection(url, user, password)) {
                        c.setAutoCommit(false);
                        lock(c, id, "SHARE");
                        sharesHeld.countDown();
                        assertTrue(release.await(10, TimeUnit.SECONDS));
                        c.rollback();
                    }
                    return null;
                }));
            }
            // Cả hai FOR SHARE cùng giữ được: validate chọn Category
            // SYSTEM không xếp hàng toàn sàn như FOR UPDATE.
            assertTrue(sharesHeld.await(10, TimeUnit.SECONDS),
                    "hai FOR SHARE phải cùng giữ được một Category");

            // FOR UPDATE (ngưng/sửa) phải chờ: lock_timeout ngắn thì lỗi
            // thay vì chen giữa transaction đang validate/gắn Product.
            try (Connection c = DriverManager.getConnection(url, user, password)) {
                c.setAutoCommit(false);
                try (PreparedStatement ps = c.prepareStatement(
                        "SET LOCAL lock_timeout = '500ms'")) {
                    ps.execute();
                }
                SQLException blocked = assertThrows(SQLException.class,
                        () -> lock(c, id, "UPDATE"));
                assertEquals("55P03", blocked.getSQLState());
                c.rollback();
            }
            release.countDown();
            for (Future<?> share : shares) {
                share.get(10, TimeUnit.SECONDS);
            }
            // Sau khi FOR SHARE thả, FOR UPDATE lấy được ngay.
            try (Connection c = DriverManager.getConnection(url, user, password)) {
                c.setAutoCommit(false);
                lock(c, id, "UPDATE");
                c.rollback();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ascendingCategoryLocksTwoWayReplaceDoNotDeadlock() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String first = insertCommittedCategory("PGA" + suffix, false, "merchant-pg");
        String second = insertCommittedCategory("PGB" + suffix, false, "merchant-pg");
        // Replace A->B và B->A đều khóa categoryId tăng dần như
        // CategoryWriteApiWriteImpl, nên một bên chờ bên kia thay vì
        // deadlock AB-BA.
        List<String> ascending = new ArrayList<>(List.of(first, second));
        ascending.sort(String::compareTo);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                runs.add(pool.submit(() -> {
                    try (Connection c = DriverManager.getConnection(url, user, password)) {
                        c.setAutoCommit(false);
                        for (String categoryId : ascending) {
                            lock(c, categoryId, "UPDATE");
                            Thread.sleep(200);
                        }
                        c.rollback();
                    }
                    return null;
                }));
            }
            for (Future<?> run : runs) {
                run.get(15, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void duplicateMerchantCodeRaceRejectedByPartialUnique() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String code = "PGDUP" + suffix;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // Hai request tạo trùng mã trong cùng Merchant, khác hoa/
            // thường: đúng một bên commit được, bên còn lại nhận
            // unique_violation 23505 để service map 409
            // CATEGORY_CODE_ALREADY_EXISTS (không 500, không lộ tenant).
            List<Future<String>> runs = new ArrayList<>();
            for (String variant : List.of(code, code.toLowerCase())) {
                runs.add(pool.submit(() -> {
                    String id = UUID.randomUUID().toString();
                    try (Connection c = DriverManager.getConnection(url, user, password)) {
                        c.setAutoCommit(false);
                        try (PreparedStatement ps = c.prepareStatement("""
                                INSERT INTO category_schema.categories
                                  (category_id, code, name, status, sort_order,
                                   initial_category, owner_merchant_id,
                                   created_at, updated_at, version)
                                VALUES (?, ?, 'Pg duplicate', 'ACTIVE', 0,
                                        false, 'merchant-pg', now(), now(), 0)""")) {
                            ps.setString(1, id);
                            ps.setString(2, variant);
                            ps.executeUpdate();
                        }
                        Thread.sleep(300);
                        c.commit();
                        CREATED_IDS.add(id);
                        return "COMMITTED";
                    } catch (SQLException e) {
                        return e.getSQLState();
                    }
                }));
            }
            List<String> outcomes = new ArrayList<>();
            for (Future<String> run : runs) {
                outcomes.add(run.get(15, TimeUnit.SECONDS));
            }
            assertEquals(1, outcomes.stream()
                    .filter("COMMITTED"::equals).count(), outcomes.toString());
            assertEquals(1, outcomes.stream()
                    .filter("23505"::equals).count(), outcomes.toString());
        } finally {
            pool.shutdownNow();
        }
    }
}
