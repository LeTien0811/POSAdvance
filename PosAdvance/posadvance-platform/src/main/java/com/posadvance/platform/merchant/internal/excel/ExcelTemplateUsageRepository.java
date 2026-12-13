package com.posadvance.platform.merchant.internal.excel;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

/** Truy vấn bằng chứng xuất file luôn kèm Merchant/Store/tham chiếu nghiệp vụ. */
public interface ExcelTemplateUsageRepository extends JpaRepository<ExcelTemplateUsageEntity, UUID> {
    Optional<ExcelTemplateUsageEntity> findByIdAndMerchantIdAndStoreIdAndBusinessRef(
            UUID id, String merchantId, String storeId, String businessRef);
}
