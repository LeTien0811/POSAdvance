package com.posadvance.platform.merchant.internal.excel;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Truy vấn phiên bản mẫu luôn kèm merchantId để không lộ mẫu tenant khác. */
public interface ExcelTemplateVersionRepository extends JpaRepository<ExcelTemplateVersionEntity, UUID> {
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM merchants_schema.excel_template_archives
                WHERE version_id = :versionId AND effective_at <= :atTime
            )
            """, nativeQuery = true)
    boolean isArchivedAt(@Param("versionId") UUID versionId, @Param("atTime") Instant atTime);

    List<ExcelTemplateVersionEntity> findByMerchantIdAndKindOrderByRevisionDesc(String merchantId, String kind);
}
