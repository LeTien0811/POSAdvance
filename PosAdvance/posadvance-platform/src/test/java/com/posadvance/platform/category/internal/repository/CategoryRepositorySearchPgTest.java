package com.posadvance.platform.category.internal.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lỗi 1 (2026-12-19): GET /api/v1/categories/system?page=0&size=100
 * &sort=sortOrder,asc&status=ACTIVE trả 500 ở local. Test thật trên
 * PostgreSQL QA (không mock repository) chạy đúng hai query
 * searchForSystem/searchForContext với keyword=null, status=ACTIVE,
 * size=100, sort sortOrder tăng dần để chứng minh JPQL + countQuery
 * tường minh parse/bind được trên Postgres (cast null keyword/status
 * không thành bytea). Credential từ env QA_CORE_DB_USER/
 * QA_CORE_DB_PASSWORD, thiếu env/DB thì tự skip (không PASS giả).
 * Flyway tắt như các PgTest khác: Owner restart Core trước để DB đã
 * migrate, rồi mới chạy test này. Muse-side NOT_RUN.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@org.springframework.test.annotation.DirtiesContext(
        classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = {
        "spring.jpa.hibernate.ddl-auto=none",
        "spring.flyway.enabled=false",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=http://127.0.0.1:18080/realms/posadvance-qa",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=http://127.0.0.1:18080/jwks",
        "spring.kafka.listener.auto-startup=false",
        "outbox.publisher.enabled=false",
        "notification.delivery.enabled=false",
        "staff.invitation.web-url=https://portal.example.test",
        "keycloak.auth-server-url=http://127.0.0.1:18080",
        "keycloak.realm=posadvance-qa",
        "keycloak.client-id=qa",
        "keycloak.client-secret=qa-dummy-not-a-real-secret",
        "staff.invitation.token-key=qa-ephemeral-invitation-key-longer-than-32-chars",
        "finance.security.aes-secret-key=0123456789abcdef0123456789abcdef",
        "app.authorization.group-owner-role-code=GROUP_OWNER",
        "finance.operational-shift.enforce=false",
        "posadvance.cash-shift.enabled=false"
})
class CategoryRepositorySearchPgTest {

    private static String url;
    private static String user;
    private static String password;

    @Autowired
    private CategoryRepository categories;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> System.getenv().getOrDefault("QA_CORE_DB_URL",
                        "jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02"));
        registry.add("spring.datasource.username",
                () -> System.getenv("QA_CORE_DB_USER"));
        registry.add("spring.datasource.password",
                () -> System.getenv("QA_CORE_DB_PASSWORD"));
    }

    @BeforeAll
    static void checkPgAvailable() {
        url = System.getenv().getOrDefault("QA_CORE_DB_URL",
                "jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02");
        user = System.getenv("QA_CORE_DB_USER");
        password = System.getenv("QA_CORE_DB_PASSWORD");
        Assumptions.assumeTrue(user != null && password != null,
                "QA_CORE_DB_USER/QA_CORE_DB_PASSWORD chưa đặt, bỏ qua Pg category search test");
        String host = "127.0.0.1";
        int port = 55432;
        try {
            URI uri = URI.create(url.substring("jdbc:".length()));
            if (uri.getHost() != null) {
                host = uri.getHost();
            }
            if (uri.getPort() > 0) {
                port = uri.getPort();
            }
        } catch (Exception ignored) {
            // Giữ mặc định QA local ở trên.
        }
        boolean reachable = false;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "QA Postgres không kết nối được: " + host + ":" + port);
    }

    @Test
    @Transactional(readOnly = true)
    void searchForSystemNullKeywordActiveSortOrderPage100() {
        var page = categories.searchForSystem(null, "ACTIVE",
                PageRequest.of(0, 100, Sort.by("sortOrder").ascending()));
        assertNotNull(page);
        assertTrue(page.getTotalElements() >= page.getContent().size());
        assertTrue(page.getContent().stream()
                .allMatch(c -> c.isInitialCategory() && "ACTIVE".equals(c.getStatus())));
        for (int i = 1; i < page.getContent().size(); i++) {
            Integer previous = page.getContent().get(i - 1).getSortOrder();
            Integer current = page.getContent().get(i).getSortOrder();
            assertTrue(previous == null || current == null || previous <= current,
                    "sortOrder phải tăng dần");
        }
    }

    @Test
    @Transactional(readOnly = true)
    void searchForContextNullKeywordActiveSortOrderPage100() {
        var page = categories.searchForContext(null, true, false, false,
                null, "ACTIVE",
                PageRequest.of(0, 100, Sort.by("sortOrder").ascending()));
        assertNotNull(page);
        assertTrue(page.getTotalElements() >= page.getContent().size());
        assertTrue(page.getContent().stream()
                .allMatch(c -> c.isInitialCategory() && "ACTIVE".equals(c.getStatus())));
        // Cùng điều kiện SYSTEM ACTIVE như searchForSystem nên tổng khớp.
        var system = categories.searchForSystem(null, "ACTIVE",
                PageRequest.of(0, 100, Sort.by("sortOrder").ascending()));
        assertEquals(system.getTotalElements(), page.getTotalElements());
    }
}
