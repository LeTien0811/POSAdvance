package com.posadvance.platform.price.internal.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.posadvance.platform.price.internal.entity.SystemProductBasePrice;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SystemProductBasePriceRepository extends JpaRepository<SystemProductBasePrice, String> {

    Optional<SystemProductBasePrice> findByProductId(String productId);

    Optional<SystemProductBasePrice> findByProductIdAndStatus(String productId, String status);

    List<SystemProductBasePrice> findByProductIdIn(Collection<String> productIds);

    List<SystemProductBasePrice> findByProductIdInAndStatus(Collection<String> productIds, String status);

    boolean existsByProductId(String productId);

    Page<SystemProductBasePrice> findByStatus(String status, Pageable pageable);
}
