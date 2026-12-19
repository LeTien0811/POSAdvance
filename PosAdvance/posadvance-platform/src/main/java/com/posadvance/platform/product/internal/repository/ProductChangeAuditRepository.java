package com.posadvance.platform.product.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.product.internal.entity.ProductChangeAudit;

/** Audit append-only Product (V5_143); chi ghi, khong sua/xoa. */
public interface ProductChangeAuditRepository
        extends JpaRepository<ProductChangeAudit, String> {
}
