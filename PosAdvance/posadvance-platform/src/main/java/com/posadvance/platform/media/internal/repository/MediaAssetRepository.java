package com.posadvance.platform.media.internal.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.posadvance.platform.media.internal.entity.MediaAsset;

/**
 * Repository nội bộ module media; module khác không import trực tiếp,
 * đi qua MediaAssetApi (Commit 1b).
 */
public interface MediaAssetRepository extends JpaRepository<MediaAsset, String> {

    Optional<MediaAsset> findByPublicId(String publicId);
}
