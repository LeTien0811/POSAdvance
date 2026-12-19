package com.posadvance.platform.product.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.product.internal.entity.VatClassificationAudit;

/**
 * Repository noi bo module product; module khac khong import truc
 * tiep, di qua Query API cua module product (Dot 3A).
 */
public interface VatClassificationAuditRepository extends JpaRepository<VatClassificationAudit, String> {
}
