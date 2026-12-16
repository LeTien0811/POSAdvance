package com.posadvance.platform.merchant.internal.repository;

import com.posadvance.platform.merchant.internal.entity.BusinessActivities;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface BusinessActivitiesRepository extends JpaRepository<BusinessActivities, String> {
    Optional<BusinessActivities> findByCode(String code);

    Page<BusinessActivities> findAll(Pageable pageable);
}
