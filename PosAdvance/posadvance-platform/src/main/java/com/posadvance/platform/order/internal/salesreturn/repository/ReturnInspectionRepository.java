package com.posadvance.platform.order.internal.salesreturn.repository;

import com.posadvance.platform.order.internal.salesreturn.entity.ReturnInspection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ReturnInspectionRepository extends JpaRepository<ReturnInspection, UUID> {

    Optional<ReturnInspection> findByReturnCaseItemId(UUID returnCaseItemId);
}
