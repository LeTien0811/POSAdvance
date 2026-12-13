package com.posadvance.platform.store.internal.repository;

import com.posadvance.platform.store.internal.entity.StoreAudit;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StoreAuditRepository extends JpaRepository<StoreAudit, String> {
}
