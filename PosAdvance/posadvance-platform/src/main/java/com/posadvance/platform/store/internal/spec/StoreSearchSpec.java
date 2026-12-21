package com.posadvance.platform.store.internal.spec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.Store;

import jakarta.persistence.criteria.Predicate;

@Component
public class StoreSearchSpec {

    public Specification<Store> search(StoreSearchRequest request) {
        return (root, query, cb) -> {
            List<Predicate> fS = new ArrayList<>();

            if (request != null && request.keyword() != null && !request.keyword().isBlank()) {
                String keyword = request.keyword()
                        .trim()
                        .toLowerCase(Locale.ROOT);

                String pattern = "%" + keyword + "%";

                // store fields
                Predicate storeCode = cb.like(cb.lower(root.get("storeCode")), pattern);
                Predicate storeType = cb.like(cb.lower(root.get("storeType")), pattern);
                Predicate storeName = cb.like(cb.lower(root.get("storeName")), pattern);
                Predicate storeAddress = cb.like(cb.lower(root.get("storeAddress")), pattern);
                Predicate timeZoneId = cb.like(cb.lower(root.get("timeZoneId")), pattern);
                Predicate storePhone = cb.like(cb.lower(root.get("storePhone")), pattern);
                Predicate createdBy = cb.like(cb.lower(root.get("createdBy")), pattern);

                // config subquery (lấy version cao nhất của storeId đó)
                var subquery = query.subquery(Integer.class);
                var config = subquery.from(StoreConfiguration.class);

                var maxVerSubquery = subquery.subquery(Integer.class);
                var c2 = maxVerSubquery.from(StoreConfiguration.class);

                maxVerSubquery.select(cb.max(c2.get("version")))
                        .where(cb.equal(c2.get("storeId"), root.get("storeId")));

                Predicate receiptHeader = cb.like(cb.lower(config.get("receiptHeader")), pattern);
                Predicate receiptFooter = cb.like(cb.lower(config.get("receiptFooter")), pattern);
                Predicate updatedByDomain = cb.like(cb.lower(config.get("updatedByDomain")), pattern);

                subquery.select(cb.literal(1)).where(
                        cb.equal(config.get("storeId"), root.get("storeId")),
                        cb.equal(config.get("version"), maxVerSubquery),
                        cb.or(receiptHeader, receiptFooter, updatedByDomain));

                fS.add(cb.or(
                        storeCode, storeType, storeName, storeAddress,
                        timeZoneId, storePhone, createdBy,
                        cb.exists(subquery)));
            }

            if (request != null && request.manageableLifecycleOnly()) {
                fS.add(root.get("status").in("ACTIVE", "INACTIVE"));
            }

            if (request != null && request.status() != null) {
                fS.add(cb.equal(
                        root.get("status"),
                        request.status().name()));
            }

            if (request != null && request.trackingMode() != null) {
                var configQuery = query.subquery(Integer.class);
                var config = configQuery.from(StoreConfiguration.class);
                configQuery.select(cb.literal(1)).where(
                        cb.equal(config.get("storeId"), root.get("storeId")),
                        cb.equal(config.get("inventoryTrackingMode"), request.trackingMode().name()));
                fS.add(cb.exists(configQuery));
            }

            return cb.and(fS.toArray(new Predicate[0]));
        };
    }
}
