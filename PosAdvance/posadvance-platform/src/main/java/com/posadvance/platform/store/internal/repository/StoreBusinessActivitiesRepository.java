package com.posadvance.platform.store.internal.repository;


import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.store.internal.entity.StoreBusinessActivities;

import java.util.List;

@Repository
public interface StoreBusinessActivitiesRepository extends JpaRepository<StoreBusinessActivities, StoreBusinessActivities.StoreBusinessActivitiesId> {
    @Query("SELECT s.activitiesId FROM StoreBusinessActivities s WHERE s.storeId = :storeId")
    List<String> findActivitiesIdByStoreId(@Param("storeId") String storeId);

    boolean existsByStoreIdAndIsPrimaryTrue(String storeId);

    List<StoreBusinessActivities> findByStoreId(String storeId);

    boolean existsByStoreIdAndActivitiesId(String storeId, String activitiesId);
}
