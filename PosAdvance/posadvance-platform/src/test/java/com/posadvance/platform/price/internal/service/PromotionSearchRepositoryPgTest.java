package com.posadvance.platform.price.internal.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionStore;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceConfiguration;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;

/**
 * UAT 2026-12-20: mở trang khuyến mãi 500 trên PostgreSQL vì JPQL
 * {@code (:fromTime IS NULL OR ...)} với Instant null không suy được
 * kiểu tham số. Search đã chuyển sang Specification (filter null
 * bỏ hẳn mệnh đề); test này chạy repository thật trên PostgreSQL
 * QA với toàn bộ filter null, kèm ca lọc Điểm/khoảng thời gian/
 * keyword. Credential từ env QA_CORE_DB_USER/QA_CORE_DB_PASSWORD,
 * thiếu env/DB thì tự skip (skip không phải PASS). Fixture nằm
 * trong transaction rollback, không để lại dữ liệu. Chưa chạy phía
 * Muse (NOT_RUN); Owner chạy sau khi restart Core:
 * mvn -Dtest=PromotionSearchRepositoryPgTest test
 */
class PromotionSearchRepositoryPgTest {

    private static String url;
    private static String user;
    private static String password;

    @BeforeAll
    static void checkPgAvailable() {
        url = System.getenv().getOrDefault("QA_CORE_DB_URL",
                "jdbc:postgresql://127.0.0.1:55432/posadvance_core_qa_02");
        user = System.getenv("QA_CORE_DB_USER");
        password = System.getenv("QA_CORE_DB_PASSWORD");
        Assumptions.assumeTrue(user != null && password != null,
                "QA_CORE_DB_USER/QA_CORE_DB_PASSWORD chua dat, bo qua Pg test");
        boolean reachable = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", 55432), 1000);
            reachable = true;
        } catch (Exception ignored) {
        }
        Assumptions.assumeTrue(reachable, "QA Postgres 127.0.0.1:55432 not reachable");
    }

    @Test
    void searchWithAllFiltersNullRunsOnPostgres() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String merchantId = "pgtest-merchant-" + suffix;
        String storeId = "pgtest-store-" + suffix;
        Instant now = Instant.now();

        EntityManagerFactory emf = new PersistenceConfiguration("promotion-search-pgtest")
                .managedClass(Promotion.class)
                .managedClass(PromotionStore.class)
                .property("jakarta.persistence.jdbc.driver", "org.postgresql.Driver")
                .property("jakarta.persistence.jdbc.url", url)
                .property("jakarta.persistence.jdbc.user", user)
                .property("jakarta.persistence.jdbc.password", password)
                .property("hibernate.hbm2ddl.auto", "none")
                .createEntityManagerFactory();
        EntityManager em = emf.createEntityManager();
        try {
            em.getTransaction().begin();
            Promotion storeProgram = Promotion.builder()
                    .merchantId(merchantId)
                    .name("PgTest Khuyen Mai Diem")
                    .scopeType(PromotionScopeType.STORE)
                    .status(PromotionStatus.PUBLISHED)
                    .startsAt(now.minus(1, ChronoUnit.DAYS))
                    .endsAt(now.plus(1, ChronoUnit.DAYS))
                    .build();
            Promotion merchantProgram = Promotion.builder()
                    .merchantId(merchantId)
                    .name("PgTest Chuong Trinh Chuoi")
                    .scopeType(PromotionScopeType.MERCHANT)
                    .status(PromotionStatus.DRAFT)
                    .startsAt(now.minus(1, ChronoUnit.DAYS))
                    .endsAt(now.plus(1, ChronoUnit.DAYS))
                    .build();
            em.persist(storeProgram);
            em.persist(merchantProgram);
            em.flush();
            em.persist(PromotionStore.builder()
                    .promotionId(storeProgram.getId())
                    .merchantId(merchantId)
                    .storeId(storeId)
                    .build());
            em.flush();
            em.clear();

            PromotionRepository repository =
                    new JpaRepositoryFactory(em).getRepository(PromotionRepository.class);
            var pageable = PageRequest.of(0, 20,
                    Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id")));

            // Ca lỗi UAT: mọi filter null không được bind tham số null.
            Page<Promotion> all = repository.search(
                    merchantId, null, null, null, null, null, null, pageable);
            assertEquals(2, all.getTotalElements());

            // Lọc Điểm: chương trình STORE chứa Điểm + chương trình Chuỗi.
            Page<Promotion> byStore = repository.search(
                    merchantId, null, null, null, storeId, null, null, pageable);
            assertEquals(2, byStore.getTotalElements());

            // Keyword literal không phân biệt hoa/thường.
            Page<Promotion> byKeyword = repository.search(
                    merchantId, null, null, "khuyen mai", null, null, null, pageable);
            assertEquals(1, byKeyword.getTotalElements());
            assertEquals(storeProgram.getId(), byKeyword.getContent().get(0).getId());

            // Khoảng thời gian chồng lấn nửa mở: from sau endsAt thì rỗng.
            Page<Promotion> afterEnd = repository.search(
                    merchantId, null, null, null, null,
                    now.plus(2, ChronoUnit.DAYS), null, pageable);
            assertTrue(afterEnd.isEmpty());
            Page<Promotion> overlapping = repository.search(
                    merchantId, PromotionStatus.PUBLISHED, PromotionScopeType.STORE,
                    null, storeId, now, now.plus(12, ChronoUnit.HOURS), pageable);
            assertEquals(1, overlapping.getTotalElements());
        } finally {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            em.close();
            emf.close();
        }
    }
}
