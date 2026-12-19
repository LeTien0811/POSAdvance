package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.exception.ResourceNotFoundException;
import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.price.api.dto.request.PromotionItemRequest;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.api.dto.response.PromotionItemResponse;
import com.posadvance.platform.price.api.dto.response.PromotionResponse;
import com.posadvance.platform.price.internal.entity.Promotion;
import com.posadvance.platform.price.internal.entity.PromotionItem;
import com.posadvance.platform.price.internal.entity.PromotionStore;
import com.posadvance.platform.price.internal.enums.PromotionConflictPolicy;
import com.posadvance.platform.price.internal.enums.PromotionScopeType;
import com.posadvance.platform.price.internal.enums.PromotionStatus;
import com.posadvance.platform.price.internal.repository.PromotionItemRepository;
import com.posadvance.platform.price.internal.repository.PromotionRepository;
import com.posadvance.platform.price.internal.repository.PromotionStoreRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionService {

    private final PromotionRepository promotionRepository;
    private final PromotionStoreRepository promotionStoreRepository;
    private final PromotionItemRepository promotionItemRepository;
    private final org.springframework.beans.factory.ObjectProvider<com.posadvance.platform.product.api.ProductApi> productApiProvider;

    /**
     * Lấy bean ProductApi thật do module sở hữu cung cấp.
     *
     * <p>BLOCKED_DECISION: contract này chưa có implementation đã chốt nguồn
     * dữ liệu/tenant scope, nên consumer chỉ giữ ObjectProvider để Spring
     * context khởi động được. Thiếu bean (hoặc có nhiều bean) thì dừng ngay
     * tại điểm dùng với lỗi 503 PRODUCT_PROVIDER_UNAVAILABLE: không trả dữ liệu giả, không bỏ qua
     * kiểm tra tenant/permission và không để NullPointerException che lỗi.
     * Khi module sở hữu có implementation thật, helper này tự nhận bean đó.</p>
     */
    private com.posadvance.platform.product.api.ProductApi productApi() {
        com.posadvance.platform.product.api.ProductApi provider = productApiProvider == null ? null : productApiProvider.getIfUnique();
        if (provider == null) {
            throw new BusinessException("PRODUCT_PROVIDER_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE);
        }
        return provider;
    }

    private final PricingTargetAccess pricingAccess;
    private final PricingUnitResolver pricingUnitResolver;
    @org.springframework.beans.factory.annotation.Value("${posadvance.pricing.stacking-enabled:false}")
    private boolean stackingEnabled;

    @Transactional
    public PromotionResponse createPromotion(PromotionRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        validateRequest(request, merchantId);

        // 1. Kiểm tra thời gian
        if (request.getStartsAt() == null || request.getEndsAt() == null || !request.getStartsAt().isBefore(request.getEndsAt())) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải trước thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        // 2. Kiểm tra scope type
        if (request.getScopeType() == PromotionScopeType.STORE && (request.getStoreIds() == null || request.getStoreIds().isEmpty())) {
            throw new BusinessException("Khuyến mãi phạm vi STORE bắt buộc phải chỉ định danh sách storeIds", HttpStatus.BAD_REQUEST);
        }

        // 3. Validate items
        if (request.getItems() != null && !request.getItems().isEmpty()) {
            for (PromotionItemRequest item : request.getItems()) {
                boolean productExists = productApi().existsProduct(merchantId, item.getMerchantProductId());
                if (!productExists) {
                    throw new ResourceNotFoundException("Sản phẩm không tồn tại hoặc không thuộc Merchant: " + item.getMerchantProductId());
                }
            }
        }

        Promotion promo = Promotion.builder()
                .merchantId(merchantId)
                .name(request.getName().trim())
                .description(request.getDescription())
                .scopeType(request.getScopeType())
                .conflictPolicy(requestPolicy(request))
                .priority(Objects.requireNonNullElse(request.getPriority(), 0))
                .stackingGroup(normalizeGroup(request.getStackingGroup()))
                .startsAt(Promotion.toInstant(request.getStartsAt()))
                .endsAt(Promotion.toInstant(request.getEndsAt()))
                .concentratedProgram(Boolean.TRUE.equals(request.getConcentratedProgram()))
                .legalReference(normalizeLegalReference(request))
                .status(PromotionStatus.DRAFT)
                .createdByMembershipId(membershipId)
                .updatedByMembershipId(membershipId)
                .build();

        Promotion saved = promotionRepository.save(promo);

        // Lưu danh sách stores
        List<String> savedStoreIds = new ArrayList<>();
        if (request.getScopeType() == PromotionScopeType.STORE && request.getStoreIds() != null) {
            for (String storeId : request.getStoreIds()) {
                PromotionStore ps = PromotionStore.builder()
                        .promotionId(saved.getId())
                        .storeId(storeId)
                        .build();
                promotionStoreRepository.save(ps);
                savedStoreIds.add(storeId);
            }
        }

        // Lưu danh sách items
        List<PromotionItem> savedItems = new ArrayList<>();
        if (request.getItems() != null) {
            for (PromotionItemRequest itemReq : request.getItems()) {
                PromotionItem pi = PromotionItem.builder()
                        .promotionId(saved.getId())
                        .merchantProductId(itemReq.getMerchantProductId())
                        .unitCode(pricingUnitResolver.resolveUnitCode(
                                merchantId, itemReq.getMerchantProductId(),
                                itemReq.getUnitCode(), null))
                        .pricingMethod(itemReq.getPricingMethod())
                        .value(itemReq.getValue())
                        .minQuantity(itemReq.getMinQuantity() != null ? itemReq.getMinQuantity() : java.math.BigDecimal.ONE)
                        .build();
                savedItems.add(promotionItemRepository.save(pi));
            }
        }

        log.info("Merchant {} tạo khuyến mãi {} [{}] thành công", merchantId, saved.getName(), saved.getId());
        return mapToResponse(saved, savedStoreIds, savedItems);
    }

    @Transactional
    public PromotionResponse updatePromotion(String id, PromotionRequest request) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        Promotion promo = promotionRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chương trình khuyến mãi với ID: " + id));
        requireTargets(promo.getMerchantId(), promo.getScopeType(), promotionStoreRepository.findByPromotionId(promo.getId()).stream().map(PromotionStore::getStoreId).toList(), promo.getId(), "PROMOTION_MANAGEMENT");

        if (promo.getStatus() != PromotionStatus.DRAFT) {
            throw new BusinessException("PROMOTION_NOT_DRAFT", HttpStatus.CONFLICT);
        }
        validateRequest(request, merchantId);

        LocalDateTime startsAt = request.getStartsAt() != null ? request.getStartsAt() : promo.startsAtLocal();
        LocalDateTime endsAt = request.getEndsAt() != null ? request.getEndsAt() : promo.endsAtLocal();

        if (!startsAt.isBefore(endsAt)) {
            throw new BusinessException("Thời điểm bắt đầu (startsAt) phải trước thời điểm kết thúc (endsAt)", HttpStatus.BAD_REQUEST);
        }

        promo.setName(request.getName().trim());
        promo.setDescription(request.getDescription());
        promo.setScopeType(request.getScopeType());
        promo.setConflictPolicy(requestPolicy(request));
        promo.setPriority(Objects.requireNonNullElse(request.getPriority(), 0));
        promo.setStackingGroup(normalizeGroup(request.getStackingGroup()));
        promo.setStartsAt(Promotion.toInstant(startsAt));
        promo.setEndsAt(Promotion.toInstant(endsAt));
        promo.setConcentratedProgram(Boolean.TRUE.equals(request.getConcentratedProgram()));
        promo.setLegalReference(normalizeLegalReference(request));
        promo.setUpdatedByMembershipId(membershipId);

        Promotion saved = promotionRepository.save(promo);

        // Cập nhật stores nếu có cung cấp
        if (request.getScopeType() == PromotionScopeType.MERCHANT || request.getStoreIds() != null) {
            promotionStoreRepository.deleteByPromotionId(saved.getId());
            if (request.getScopeType() == PromotionScopeType.STORE) {
                for (String storeId : request.getStoreIds()) {
                    promotionStoreRepository.save(PromotionStore.builder()
                            .promotionId(saved.getId())
                            .storeId(storeId)
                            .build());
                }
            }
        }

        // Cập nhật items nếu có cung cấp
        if (request.getItems() != null) {
            promotionItemRepository.deleteByPromotionId(saved.getId());
            for (PromotionItemRequest itemReq : request.getItems()) {
                promotionItemRepository.save(PromotionItem.builder()
                        .promotionId(saved.getId())
                        .merchantProductId(itemReq.getMerchantProductId())
                        .unitCode(pricingUnitResolver.resolveUnitCode(
                                merchantId, itemReq.getMerchantProductId(),
                                itemReq.getUnitCode(), null))
                        .pricingMethod(itemReq.getPricingMethod())
                        .value(itemReq.getValue())
                        .minQuantity(itemReq.getMinQuantity() != null ? itemReq.getMinQuantity() : java.math.BigDecimal.ONE)
                        .build());
            }
        }

        // Nếu đang ở trạng thái PUBLISHED, kiểm tra overlap sau khi update
        if (saved.getStatus() == PromotionStatus.PUBLISHED) {
            validateOverlap(saved);
        }

        List<String> storeIds = promotionStoreRepository.findByPromotionId(saved.getId())
                .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(saved.getId());

        log.info("Merchant {} cập nhật khuyến mãi {}", merchantId, saved.getId());
        return mapToResponse(saved, storeIds, items);
    }

    @Transactional
    public PromotionResponse publishPromotion(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        Promotion promo = promotionRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chương trình khuyến mãi với ID: " + id));
        requireTargets(promo.getMerchantId(), promo.getScopeType(), promotionStoreRepository.findByPromotionId(promo.getId()).stream().map(PromotionStore::getStoreId).toList(), promo.getId(), "PROMOTION_MANAGEMENT");

        if (promo.getStatus() == PromotionStatus.CANCELLED) {
            throw new BusinessException("Không thể xuất bản khuyến mãi đã bị hủy", HttpStatus.BAD_REQUEST);
        }

        if (promotionItemRepository.findByPromotionId(promo.getId()).isEmpty()) {
            throw new BusinessException("PROMOTION_NO_ITEMS", HttpStatus.BAD_REQUEST);
        }
        if (PromotionSelection.policy(promo) == PromotionConflictPolicy.STACKING && !stackingEnabled)
            throw new BusinessException("PROMOTION_STACKING_NOT_ENABLED", HttpStatus.CONFLICT);
        // Kiểm tra overlap trước khi xuất bản
        validateOverlap(promo);

        promo.setStatus(PromotionStatus.PUBLISHED);
        promo.setUpdatedByMembershipId(membershipId);
        Promotion saved = promotionRepository.save(promo);

        List<String> storeIds = promotionStoreRepository.findByPromotionId(saved.getId())
                .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(saved.getId());

        log.info("Merchant {} đã xuất bản chương trình khuyến mãi {}", merchantId, saved.getId());
        return mapToResponse(saved, storeIds, items);
    }

    @Transactional
    public PromotionResponse cancelPromotion(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        String membershipId = SecurityUtils.getCurrentMembershipId();

        Promotion promo = promotionRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chương trình khuyến mãi với ID: " + id));
        requireTargets(promo.getMerchantId(), promo.getScopeType(), promotionStoreRepository.findByPromotionId(promo.getId()).stream().map(PromotionStore::getStoreId).toList(), promo.getId(), "PROMOTION_MANAGEMENT");

        if (promo.getStatus() == PromotionStatus.CANCELLED) {
            throw new BusinessException("PROMOTION_ALREADY_CANCELLED", HttpStatus.CONFLICT);
        }
        promo.setStatus(PromotionStatus.CANCELLED);
        promo.setUpdatedByMembershipId(membershipId);
        Promotion saved = promotionRepository.save(promo);

        List<String> storeIds = promotionStoreRepository.findByPromotionId(saved.getId())
                .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(saved.getId());

        log.info("Merchant {} đã hủy chương trình khuyến mãi {}", merchantId, saved.getId());
        return mapToResponse(saved, storeIds, items);
    }

    @Transactional(readOnly = true)
    public PromotionResponse getPromotionById(String id) {
        String merchantId = SecurityUtils.getCurrentMerchantIdOptional();
        Promotion promo = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy chương trình khuyến mãi với ID: " + id));
        requireTargets(promo.getMerchantId(), promo.getScopeType(), promotionStoreRepository.findByPromotionId(promo.getId()).stream().map(PromotionStore::getStoreId).toList(), promo.getId(), "PROMOTION_CATALOG");

        if (merchantId == null || !merchantId.equals(promo.getMerchantId())) {
            throw new BusinessException("Không có quyền xem khuyến mãi của Merchant khác", HttpStatus.FORBIDDEN);
        }

        List<String> storeIds = promotionStoreRepository.findByPromotionId(promo.getId())
                .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(promo.getId());

        return mapToResponse(promo, storeIds, items);
    }

    @Transactional(readOnly = true)
    public Page<PromotionResponse> searchPromotions(
            PromotionStatus status,
            PromotionScopeType scopeType,
            String keyword,
            Pageable pageable) {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        pricingAccess.require("PROMOTION_CATALOG", "PROMOTION", null, merchantId, null);
        Page<Promotion> page = promotionRepository.search(merchantId, status, scopeType, keyword, pageable);

        List<String> promoIds = page.getContent().stream().map(Promotion::getId).collect(Collectors.toList());
        Map<String, List<String>> storeMap = promotionStoreRepository.findByPromotionIdIn(promoIds).stream()
                .collect(Collectors.groupingBy(PromotionStore::getPromotionId,
                        Collectors.mapping(PromotionStore::getStoreId, Collectors.toList())));
        Map<String, List<PromotionItem>> itemMap = promotionItemRepository.findByPromotionIdIn(promoIds).stream()
                .collect(Collectors.groupingBy(PromotionItem::getPromotionId));

        return page.map(p -> mapToResponse(
                p,
                storeMap.getOrDefault(p.getId(), Collections.emptyList()),
                itemMap.getOrDefault(p.getId(), Collections.emptyList())
        ));
    }

    private static PromotionConflictPolicy requestPolicy(PromotionRequest request) {
        return Objects.requireNonNullElse(request.getConflictPolicy(), PromotionConflictPolicy.BEST_PRICE);
    }
    private static String normalizeGroup(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
    private void requireTargets(String merchantId, PromotionScopeType scope, List<String> stores, String id, String action) {
        if (scope == PromotionScopeType.MERCHANT) {
            if (stores != null && !stores.isEmpty()) throw new BusinessException("PROMOTION_SCOPE_MISMATCH", HttpStatus.BAD_REQUEST);
            pricingAccess.require(action, "PROMOTION", id, merchantId, null);
        } else {
            if (stores == null || stores.isEmpty()) throw new BusinessException("PROMOTION_STORE_REQUIRED", HttpStatus.BAD_REQUEST);
            for (String store : stores) pricingAccess.require(action, "PROMOTION", id, merchantId, store);
        }
    }

    /**
     * Chuẩn hóa căn cứ pháp lý chương trình tập trung (Đợt 5
     * Commit 1): concentratedProgram=true bắt buộc legalReference
     * 1..500 sau trim, khớp DB CHECK ck_promotions_concentrated_legal;
     * không tập trung thì legalReference rỗng thành null.
     */
    private static String normalizeLegalReference(PromotionRequest request) {
        String legal = request.getLegalReference() == null
                ? null : request.getLegalReference().trim();
        if (legal != null && legal.isEmpty()) {
            legal = null;
        }
        if (legal != null && legal.length() > 500) {
            throw new BusinessException("PROMOTION_LEGAL_REFERENCE_INVALID", HttpStatus.BAD_REQUEST);
        }
        if (Boolean.TRUE.equals(request.getConcentratedProgram()) && legal == null) {
            throw new BusinessException("PROMOTION_LEGAL_REFERENCE_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return legal;
    }

    private void validateRequest(PromotionRequest request, String merchantId) {
        if (request == null || request.getName() == null || request.getName().isBlank()
                || request.getName().trim().length() > 160 || request.getScopeType() == null
                || request.getStartsAt() == null || request.getEndsAt() == null
                || !request.getStartsAt().isBefore(request.getEndsAt())
                || request.getItems() == null || request.getItems().isEmpty()
                || (request.getDescription() != null && request.getDescription().length() > 500)) {
            throw new BusinessException("PROMOTION_INVALID_REQUEST", HttpStatus.BAD_REQUEST);
        }
        if (request.getScopeType() == PromotionScopeType.STORE
                && (request.getStoreIds() == null || request.getStoreIds().isEmpty())) {
            throw new BusinessException("PROMOTION_STORE_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        if (request.getStoreIds() != null && (request.getStoreIds().stream().anyMatch(id -> id == null || id.isBlank())
                || new HashSet<>(request.getStoreIds()).size() != request.getStoreIds().size())) {
            throw new BusinessException("PROMOTION_INVALID_STORES", HttpStatus.BAD_REQUEST);
        }
        requireTargets(merchantId, request.getScopeType(), request.getStoreIds(), null, "PROMOTION_MANAGEMENT");
        var policy = requestPolicy(request);
        String group = normalizeGroup(request.getStackingGroup());
        if (Objects.requireNonNullElse(request.getPriority(), 0) < 0
                || (policy == PromotionConflictPolicy.STACKING && (group == null || group.length() > 64))
                || (policy != PromotionConflictPolicy.STACKING && group != null))
            throw new BusinessException("PROMOTION_INVALID_POLICY", HttpStatus.BAD_REQUEST);
        normalizeLegalReference(request);
        Set<String> ids = new HashSet<>();
        for (PromotionItemRequest item : request.getItems()) {
            if (item == null || item.getMerchantProductId() == null
                    || !ids.add(item.getMerchantProductId() + "|"
                            + PricingUnitResolver.normalize(item.getUnitCode()))
                    || !productApi().existsProduct(merchantId, item.getMerchantProductId())) {
                throw new BusinessException("PROMOTION_INVALID_PRODUCT", HttpStatus.BAD_REQUEST);
            }
            try {
                PromotionMath.validate(item.getPricingMethod(), item.getValue(), item.getMinQuantity());
                if (policy == PromotionConflictPolicy.STACKING && item.getPricingMethod() == PromotionPricingMethod.FIXED_PRICE)
                    throw new IllegalArgumentException("FIXED_PRICE cannot stack");
                var product = productApi().getProductSummary(merchantId, item.getMerchantProductId()).orElseThrow();
                if (product.storeId() != null && (request.getScopeType() != PromotionScopeType.STORE
                        || request.getStoreIds().size() != 1 || !product.storeId().equals(request.getStoreIds().get(0))))
                    throw new IllegalArgumentException("PRODUCT_STORE_MISMATCH");
            } catch (IllegalArgumentException e) {
                throw new BusinessException("PROMOTION_INVALID_RULE", HttpStatus.BAD_REQUEST);
            }
        }
    }

    private void validateOverlap(Promotion promo) {
        List<Promotion> overlappingPromos = promotionRepository.findOverlappingPublished(
                promo.getMerchantId(), promo.getStartsAt(), promo.getEndsAt(), promo.getId());

        if (overlappingPromos.isEmpty()) {
            return;
        }

        List<String> currentStoreIds = promotionStoreRepository.findByPromotionId(promo.getId())
                .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
        Set<String> currentProductIds = promotionItemRepository.findByPromotionId(promo.getId())
                .stream().map(PromotionItem::getMerchantProductId).collect(Collectors.toSet());

        for (Promotion other : overlappingPromos) {
            // Kiểm tra Store overlap:
            // Nếu một trong 2 là MERCHANT scope -> áp dụng cho mọi store -> Store overlap = true
            boolean storeOverlap;
            if (promo.getScopeType() == PromotionScopeType.MERCHANT || other.getScopeType() == PromotionScopeType.MERCHANT) {
                storeOverlap = true;
            } else {
                List<String> otherStoreIds = promotionStoreRepository.findByPromotionId(other.getId())
                        .stream().map(PromotionStore::getStoreId).collect(Collectors.toList());
                storeOverlap = currentStoreIds.stream().anyMatch(otherStoreIds::contains);
            }

            if (storeOverlap) {
                // Kiểm tra Product overlap
                Set<String> otherProductIds = promotionItemRepository.findByPromotionId(other.getId())
                        .stream().map(PromotionItem::getMerchantProductId).collect(Collectors.toSet());

                boolean productOverlap = currentProductIds.stream().anyMatch(otherProductIds::contains);
                if (productOverlap && PromotionSelection.policy(promo) != PromotionSelection.policy(other)) {
                    throw new BusinessException(
                            String.format("PROMOTION_TIME_CONFLICT: Khuyến mãi trùng sản phẩm và thời gian với chương trình đã xuất bản: '%s' (ID: %s) [%s - %s)",
                                    other.getName(), other.getId(), other.startsAtLocal(), other.endsAtLocal()),
                            HttpStatus.CONFLICT);
                }
            }
        }
    }

    private PromotionResponse mapToResponse(Promotion p, List<String> storeIds, List<PromotionItem> items) {
        List<PromotionItemResponse> itemResponses = items != null
                ? items.stream().map(this::mapItemToResponse).collect(Collectors.toList())
                : Collections.emptyList();

        return PromotionResponse.builder()
                .id(p.getId())
                .merchantId(p.getMerchantId())
                .name(p.getName())
                .description(p.getDescription())
                .scopeType(p.getScopeType())
                .conflictPolicy(PromotionSelection.policy(p))
                .priority(Objects.requireNonNullElse(p.getPriority(), 0))
                .stackingGroup(p.getStackingGroup())
                .startsAt(p.startsAtLocal())
                .endsAt(p.endsAtLocal())
                .concentratedProgram(p.isConcentratedProgram())
                .legalReference(p.getLegalReference())
                .status(p.getStatus())
                .storeIds(storeIds)
                .items(itemResponses)
                .createdByMembershipId(p.getCreatedByMembershipId())
                .updatedByMembershipId(p.getUpdatedByMembershipId())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .version(p.getVersion())
                .build();
    }

    private PromotionItemResponse mapItemToResponse(PromotionItem item) {
        return PromotionItemResponse.builder()
                .id(item.getId())
                .promotionId(item.getPromotionId())
                .merchantProductId(item.getMerchantProductId())
                .unitCode(item.getUnitCode())
                .pricingMethod(item.getPricingMethod())
                .value(item.getValue())
                .minQuantity(item.getMinQuantity())
                .createdAt(item.getCreatedAt())
                .build();
    }
}
