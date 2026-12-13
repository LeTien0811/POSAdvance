package com.posadvance.platform.notification.internal;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
interface MailVersionRepository extends JpaRepository<MailTemplateVersion,String> {
    List<MailTemplateVersion> findByTemplateIdOrderBySequenceDesc(String id);
}
