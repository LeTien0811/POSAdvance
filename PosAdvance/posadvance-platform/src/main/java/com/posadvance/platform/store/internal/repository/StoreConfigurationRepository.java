package com.posadvance.platform.store.internal.repository;

import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface StoreConfigurationRepository extends JpaRepository<StoreConfiguration, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from StoreConfiguration c where c.storeId = :storeId order by c.version desc limit 1")
    Optional<StoreConfiguration> lockLatestByStoreId(String storeId);

    Optional<StoreConfiguration> findByStoreId(String storeId);
    List<StoreConfiguration> findByStoreIdIn(Collection<String> storeIds);
}
