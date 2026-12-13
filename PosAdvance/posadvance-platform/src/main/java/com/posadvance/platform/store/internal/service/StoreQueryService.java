package com.posadvance.platform.store.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.EnumUtils;
import com.posadvance.platform.store.api.StoreQueryApi;
import com.posadvance.platform.store.api.dto.StoreSearchRequest;
import com.posadvance.platform.store.api.dto.StoreStatus;
import com.posadvance.platform.store.api.dto.StoreSummaryDto;
import com.posadvance.platform.store.internal.entity.StoreConfiguration;
import com.posadvance.platform.store.internal.entity.StoreRepository;
import com.posadvance.platform.store.internal.repository.StoreConfigurationRepository;
import com.posadvance.platform.store.internal.entity.Store;
import com.posadvance.platform.store.internal.spec.StoreSearchSpec;
import com.posadvance.platform.store.internal.utils.StoreUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class StoreQueryService implements StoreQueryApi {
    private final StoreRepository storeRepository;
    private final StoreConfigurationRepository configurations;
    private final StoreSearchSpec searchSpec;
    private final EntityManager entityManager;

    @Override
    public boolean isActiveStoreCreatedBy(String storeId, String assignmentId) {
        return storeId != null && assignmentId != null && storeRepository.findById(storeId)
                .filter(store -> StoreStatus.ACTIVE.name().equals(store.getStatus())
                        && assignmentId.equals(store.getCreatedBy()))
                .filter(store -> configurations.findByStoreId(storeId).isPresent())
                .isPresent();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public StoreSummaryDto lockActiveStore(String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Store store = storeRepository.lockById(storeId)
                .orElseThrow(() -> new BusinessException("STORE_NOT_FOUND", HttpStatus.NOT_FOUND));
        entityManager.refresh(store, LockModeType.PESSIMISTIC_WRITE);
                
        if (!StoreStatus.ACTIVE.name().equals(store.getStatus())) {
            throw new BusinessException("STORE_INACTIVE", HttpStatus.FORBIDDEN);
        }

        StoreConfiguration config = configurations.lockLatestByStoreId(storeId).orElseThrow(() -> new BusinessException(
                "STORE_HAVENT_CONFIG",
                HttpStatus.NOT_FOUND));

        return StoreUtils.mapToResponse(
                store.getStoreId(),
                store.getStoreName(),
                store.getStoreAddress(),
                store.getStorePhone(),
                store.getStoreType(),
                store.getStatus(),
                config.getReceiptHeader(),
                config.getReceiptFooter(),
                store.getTimeZoneId(),
                config.getInventoryTrackingMode(),
                store.getStoreVersion(),
                null,
                null,
                store.getCreatedAt(),
                store.getUpdatedAt());
    }

    @Override
    public Optional<StoreSummaryDto> findStoreById(String storeId) {
        if (storeId == null || storeId.isBlank()) {
            return Optional.empty();
        }
        return storeRepository.findFullStoresByIds(java.util.List.of(storeId)).stream()
                .findFirst()
                .map(this::toSummaryDto);
    }

    @Override
    public Map<String, StoreSummaryDto> findStoresByIds(Collection<String> storeIds) {
        if (storeIds == null || storeIds.isEmpty()) {
            return Map.of();
        }
        return storeRepository.findFullStoresByIds(storeIds).stream()
                .map(this::toSummaryDto)
                .collect(Collectors.toMap(StoreSummaryDto::storeId, dto -> dto));
    }

    private StoreSummaryDto toSummaryDto(Object[] row) {
        Store store = (Store) row[0];
        StoreConfiguration config = (StoreConfiguration) row[1];
        return StoreUtils.mapToResponse(
                store.getStoreId(),
                store.getStoreName(),
                store.getStoreAddress(),
                store.getStorePhone(),
                store.getStoreType(),
                store.getStatus(),
                config != null ? config.getReceiptHeader() : null,
                config != null ? config.getReceiptFooter() : null,
                store.getTimeZoneId(),
                config != null ? config.getInventoryTrackingMode() : null,
                store.getStoreVersion(),
                null,
                null,
                store.getCreatedAt(),
                store.getUpdatedAt());
    }

    @Override
    public StoreStatus findStatus(String storeId) {
        if (storeId == null || storeId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Store store = storeRepository.findById(storeId)
                .orElseThrow(() -> new BusinessException("STORE_NOT_FOUND", HttpStatus.NOT_FOUND));
        return EnumUtils.fromString(StoreStatus.class, store.getStatus());
    }

    @Override
    public Optional<String> findStoreTimeZone(String storeId) {
        if (storeId == null || storeId.isBlank()) {
            return Optional.empty();
        }
        return storeRepository.findById(storeId)
                .filter(store -> StoreStatus.ACTIVE.name().equals(store.getStatus()))
                .map(Store::getTimeZoneId);
    }

    @Override
    public Page<StoreSummaryDto> search(StoreSearchRequest request,
            Pageable pageable) {

        if (request == null) {
            throw new BusinessException("SEARC_FIELD_IS_REQUIRE", HttpStatus.FORBIDDEN);
        }

        Page<StoreSummaryDto> page = storeRepository.findBy(searchSpec.search(request),
                query -> query.as(StoreSummaryDto.class).page(pageable));

        return page;
    }

    @Override
    public Page<StoreSummaryDto> searchInStores(Collection<String> storeIds, StoreSearchRequest request,
            Pageable pageable) {
        if (storeIds == null || storeIds.isEmpty()) {
            return Page.empty(pageable);
        }
        Specification<Store> allowedStores = (root, query, builder) -> root.get("storeId").in(storeIds);
        Page<Store> found = storeRepository.findAll(allowedStores.and(searchSpec.search(request)), pageable);
        List<String> ids = found.getContent().stream().map(Store::getStoreId).toList();
        Map<String, StoreSummaryDto> summaries = findStoresByIds(ids);
        return found.map(store -> {
            StoreSummaryDto summary = summaries.get(store.getStoreId());
            if (summary == null) {
                throw new BusinessException("STORE_NOT_FOUND", HttpStatus.CONFLICT);
            }
            return summary;
        });
    }
    @Override
    public void requireCreatedForBinding(String storeId, String workingId) {
        StoreCreationEvidence.require(storeId, workingId);
    }
}
