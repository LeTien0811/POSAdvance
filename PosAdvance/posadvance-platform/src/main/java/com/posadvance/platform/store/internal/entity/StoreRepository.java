package com.posadvance.platform.store.internal.entity;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoreRepository extends JpaRepository<Store, String>, JpaSpecificationExecutor<Store> {
        boolean existsByStoreIdInAndStoreNameAndStoreAddress(Collection<String> ids, String name, String address);
        boolean existsByStoreCodeIgnoreCase(String storeCode);
        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("select s from Store s where s.storeId = :id")
        Optional<Store> lockById(@Param("id") String id);

        @Query("""
                select s, c
                from Store s
                left join StoreConfiguration c
                    on c.storeId = s.storeId
                    and c.version = (
                        select max(c2.version) from StoreConfiguration c2 where c2.storeId = s.storeId
                    )
                where s.storeId in :storeIds
                """)
        List<Object[]> findFullStoresByIds(@Param("storeIds") Collection<String> storeIds);
}
