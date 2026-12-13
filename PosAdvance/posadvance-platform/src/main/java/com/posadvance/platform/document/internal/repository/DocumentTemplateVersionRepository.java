package com.posadvance.platform.document.internal.repository;

import com.posadvance.platform.document.internal.entity.DocumentTemplateVersion;
import com.posadvance.platform.document.internal.enums.TemplateApprovalStatus;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentTemplateVersionRepository extends JpaRepository<DocumentTemplateVersion, String> {
    Optional<DocumentTemplateVersion> findByTemplateIdAndVersionId(String templateId, String versionId);
    Optional<DocumentTemplateVersion> findFirstByTemplateIdOrderByVersionNumberDesc(String templateId);
    Page<DocumentTemplateVersion> findByTemplateIdOrderByVersionNumberDesc(String templateId, Pageable pageable);
    boolean existsByTemplateIdAndApprovalStatusIn(String templateId, Collection<TemplateApprovalStatus> statuses);
}
