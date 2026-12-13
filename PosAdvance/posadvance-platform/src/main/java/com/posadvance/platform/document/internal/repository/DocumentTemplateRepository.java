package com.posadvance.platform.document.internal.repository;

import com.posadvance.platform.document.internal.entity.DocumentTemplate;
import com.posadvance.platform.document.internal.enums.OwnerScope;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface DocumentTemplateRepository extends JpaRepository<DocumentTemplate, String> {
    Page<DocumentTemplate> findByOwnerScopeAndOwnerId(OwnerScope scope, String ownerId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from DocumentTemplate t where t.templateId = :id")
    Optional<DocumentTemplate> lockById(String id);
}
