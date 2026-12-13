package com.posadvance.platform.admin.internal.persistence.repository;

import com.posadvance.platform.admin.internal.persistence.entity.PlatformSettingEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlatformSettingRepository extends JpaRepository<PlatformSettingEntity, String> {
}
