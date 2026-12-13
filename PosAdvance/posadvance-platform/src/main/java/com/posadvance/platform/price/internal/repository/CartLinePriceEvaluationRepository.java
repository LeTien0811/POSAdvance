package com.posadvance.platform.price.internal.repository;
import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.price.internal.entity.CartLinePriceEvaluation;

import java.util.Optional;
public interface CartLinePriceEvaluationRepository extends JpaRepository<CartLinePriceEvaluation,String> {
    Optional<CartLinePriceEvaluation> findBySnapshotIdAndQuantityRevision(String snapshot,long revision);
}
