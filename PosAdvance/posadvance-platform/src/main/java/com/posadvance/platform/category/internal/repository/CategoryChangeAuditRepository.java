package com.posadvance.platform.category.internal.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.category.internal.entity.CategoryChangeAudit;

/** Chỉ ghi audit (append-only); không sửa/xóa qua repository này. */
public interface CategoryChangeAuditRepository
        extends JpaRepository<CategoryChangeAudit, String> {
}
