package com.posadvance.platform.document.internal.repository;

import com.posadvance.platform.document.internal.entity.DocumentAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentAuditRepository extends JpaRepository<DocumentAudit, String> {}
