package com.posadvance.platform.admin.internal.persistence.repository;

import com.posadvance.platform.admin.internal.persistence.entity.SupportAccessRequestEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface SupportAccessRequestRepository extends JpaRepository<SupportAccessRequestEntity, UUID> {
    List<SupportAccessRequestEntity> findByRequesterUserIdOrderByCreatedAtDesc(String keycloakUserId);
}
