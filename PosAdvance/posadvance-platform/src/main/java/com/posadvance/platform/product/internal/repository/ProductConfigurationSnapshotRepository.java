package com.posadvance.platform.product.internal.repository;

import com.posadvance.platform.product.internal.entity.ProductConfigurationSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ProductConfigurationSnapshotRepository
        extends JpaRepository<ProductConfigurationSnapshot, UUID> {
}
