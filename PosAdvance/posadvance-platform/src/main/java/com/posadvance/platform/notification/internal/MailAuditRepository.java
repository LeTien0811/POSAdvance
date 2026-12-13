package com.posadvance.platform.notification.internal;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
interface MailAuditRepository extends JpaRepository<MailTemplateAudit,String> {
    List<MailTemplateAudit> findByTemplateIdOrderByOccurredAtDesc(String id);
}
