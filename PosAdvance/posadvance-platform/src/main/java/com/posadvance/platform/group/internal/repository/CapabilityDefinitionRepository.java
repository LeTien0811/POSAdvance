package com.posadvance.platform.group.internal.repository;

import com.posadvance.platform.group.internal.entity.CapabilityDefinition;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CapabilityDefinitionRepository extends JpaRepository<CapabilityDefinition, String> {
    boolean existsByCodeAndStatus(String code, String status);
    List<CapabilityDefinition> findByStatusOrderByCode(String status);
}
