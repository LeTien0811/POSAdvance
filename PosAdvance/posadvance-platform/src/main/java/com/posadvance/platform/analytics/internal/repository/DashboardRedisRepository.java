package com.posadvance.platform.analytics.internal.repository;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface DashboardRedisRepository extends CrudRepository<DashboardView, String> {
}
