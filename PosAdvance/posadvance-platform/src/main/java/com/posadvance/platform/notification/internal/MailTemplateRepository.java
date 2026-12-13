package com.posadvance.platform.notification.internal;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.*;
import com.posadvance.platform.notification.api.MailContracts.TemplateKey;
interface MailTemplateRepository extends JpaRepository<MailTemplate,String> {
    Optional<MailTemplate> findByMerchantIdAndCloneKey(String merchantId,String cloneKey);
    List<MailTemplate> findByMerchantIdOrderByTemplateKeyAsc(String merchantId);
    List<MailTemplate> findByMerchantIdAndStoreIdAndTemplateKeyAndLocaleAndRetiredFalse(String merchantId,String storeId,TemplateKey key,String locale);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select t from MailTemplate t where t.templateId=:id") Optional<MailTemplate> lockById(String id);
}
