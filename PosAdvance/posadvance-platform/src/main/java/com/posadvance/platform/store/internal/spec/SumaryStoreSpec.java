package com.posadvance.platform.store.internal.spec;

import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.Store;

import jakarta.persistence.criteria.Predicate;

public class SumaryStoreSpec {
    public Specification<Store> sumary(String storeId) {
        return (root, query, cb) -> {
            List<Predicate> fS = new ArrayList<>();
            Predicate id = cb.like(root.get("storeId"), storeId);

            var subquery = query.subquery(Integer.class);

            var maxVerSubquery = subquery.subquery(Long.class);
            var c2 = maxVerSubquery.from(StoreConfiguration.class);
            maxVerSubquery.select(cb.max(c2.get("version")))
                    .where(cb.equal(c2.get("storeId"), root.get("storeId")));

            fS.add(cb.or(
                    id,
                    cb.exists(subquery)));

            return cb.and(fS.toArray(new Predicate[0]));
        };
    }
}
