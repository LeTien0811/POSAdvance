package com.posadvance.platform.price.internal.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.posadvance.platform.catalog.api.enums.PromotionPricingMethod;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.merchant.api.dto.StoreQueryDto;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.price.api.dto.request.PromotionActionRequest;
import com.posadvance.platform.price.api.dto.request.PromotionItemRequest;
import com.posadvance.platform.price.api.dto.request.PromotionRequest;
import com.posadvance.platform.price.api.dto.response.PromotionHistoryResponse;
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
import com.posadvance.platform.product.api.ProductCatalogQueryApi;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * API quản trị chương trình khuyến mãi theo WorkingContext (Đợt 5
 * Commit 2b, kế hoạch Mục 5.2/6/7/10.3/10.5).
 *
 * <p>Ma trận: Hệ Thống Kinh Doanh (GROUP) chỉ đọc lọc Chuỗi con,
 * chưa chọn Chuỗi con thì danh sách rỗng; Chuỗi Kinh Doanh
 * (MERCHANT) CRUD nháp/publish/cancel/clone/history cho Chuỗi mình
 * và Điểm thuộc mình; Điểm Kinh Doanh (STORE) chỉ đọc chương trình
 * áp cho chính Điểm mình. Ghi ngoài Chuỗi 403, Chuỗi anh em/Điểm
 * ngoài Chuỗi 404 anti-enumeration. Header X-Context-Type/Id là
 * nguồn sự thật duy nhất về tenant; merchantId/storeId client khai
 * chỉ là bộ lọc và luôn đối chiếu nhánh đã xác thực.</p>
 *
 * <p>Vòng đời: chỉ sửa DRAFT, sửa PUBLISHED/CANCELLED 409; cấm
 * hard-delete PUBLISHED/CANCELLED; cancel reason bắt buộc 1..500,
 * publish reason tùy chọn; clone tạo DRAFT mới từ mọi trạng thái;
 * expectedVersion bắt buộc mọi ghi sửa trạng thái/nội dung (thiếu
 * 400, lệch 409). Ghi STACKING/BUY_X_GET_Y 400, mixed policy
 * BEST_PRICE/PRIORITY được phép theo comparator toàn cục của
 * engine (không chặn publish vì xung đột policy). unit_code bắt
 * buộc tường minh mọi item, xác minh product+unit ACTIVE thuộc
 * đúng Chuỗi FOR SHARE khi ghi/publish.</p>
 *
 * <p>Publish enforce trần giảm 50% Mục 10.3 và audit
 * promotion_change_audit cùng transaction mọi thay đổi. Thứ tự
 * khóa: Product FOR SHARE tăng dần → advisory lock Promotion theo
 * scopeKey → hàng Promotion FOR UPDATE → items/stores. Không JOIN
 * SQL Pricing↔Promotion: giá hiệu lực qua PricingQueryApi.</p>
 *
 * <p>Mã quyền (khớp RequirePermission ở controller và guard FE
 * Commit 3 theo ANY): đọc PROMOTION_MANAGE/PROMOTION_READ/
 * PROMOTION_CATALOG; tạo PROMOTION_MANAGE/PROMOTION_CREATE/
 * PROMOTION_MANAGEMENT; sửa/publish/cancel/clone PROMOTION_MANAGE/
 * PROMOTION_UPDATE/PROMOTION_MANAGEMENT; xóa nháp
 * PROMOTION_MANAGE/PROMOTION_DELETE/PROMOTION_MANAGEMENT.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PromotionService {

    static final List<String> READ_ACTIONS =
            List.of("PROMOTION_MANAGE", "PROMOTION_READ", "PROMOTION_CATALOG");
    static final List<String> CREATE_ACTIONS =
            List.of("PROMOTION_MANAGE", "PROMOTION_CREATE", "PROMOTION_MANAGEMENT");
    static final List<String> UPDATE_ACTIONS =
            List.of("PROMOTION_MANAGE", "PROMOTION_UPDATE", "PROMOTION_MANAGEMENT");
    static final List<String> DELETE_ACTIONS =
            List.of("PROMOTION_MANAGE", "PROMOTION_DELETE", "PROMOTION_MANAGEMENT");

    private final PromotionRepository promotionRepository;
    private final PromotionStoreRepository promotionStoreRepository;
    private final PromotionItemRepository promotionItemRepository;
    private final PricingTargetAccess pricingAccess;
    private final PricingUnitResolver pricingUnitResolver;

    // Đợt 5 Commit 2b: field-inject, không đổi constructor hiện hữu
    // ngoài việc bỏ ProductApi/stackingEnabled đã hết vai trò.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CurrentActorContextProvider actorProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrganizationBranchApi organizationBranches;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MerchantQueryApi merchantQueryApi;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingQueryApi pricingQueryApi;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PromotionWriteSupport promotionWriteSupport;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PromotionAuditWriter promotionAuditWriter;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.posadvance.platform.price.internal.repository.PromotionChangeAuditRepository promotionAuditRepository;

    @PersistenceContext
    private EntityManager entityManager;

    /** Dòng item đã chuẩn hóa để ghi/kiểm tra, unitCode luôn tường minh. */
    record ItemData(String productId, String unitCode,
            PromotionPricingMethod pricingMethod, BigDecimal value,
            BigDecimal minQuantity) {
    }

    /** Yêu cầu ghi đã validate cú pháp/nghiệp vụ cơ bản. */
    private record ValidatedRequest(String name, String description,
            PromotionScopeType scopeType, PromotionConflictPolicy conflictPolicy,
            int priority, Instant startsAt, Instant endsAt,
            List<String> storeIds, List<ItemData> items,
            boolean concentratedProgram, String legalReference,
            BigDecimal budgetAmount, String reason) {
    }

    /** Quyền ghi thực tế của actor ở cấp Chuỗi, để tính cờ DTO. */
    private record WritePermissions(boolean create, boolean update, boolean delete) {
        static final WritePermissions NONE = new WritePermissions(false, false, false);
    }

    /** Chương trình đã khóa hàng FOR UPDATE kèm items/stores đọc lại sau khóa. */
    private record LockedPromotion(Promotion promotion, List<PromotionItem> items,
            List<String> storeIds, String beforeSnapshot) {
    }

    private PromotionWorkingContext context(String contextType, String contextId) {
        var actor = actorProvider != null ? actorProvider.current()
                : SecurityUtils.requireCurrentActor();
        return PromotionWorkingContext.resolve(actor, contextType, contextId,
                organizationBranches);
    }

    /**
     * Chuỗi Kinh Doanh đích của đường đọc: Hệ Thống phải chọn Chuỗi
     * con thuộc mình (chưa chọn trả null để list rỗng/detail 404),
     * cấp còn lại lấy từ context, bộ lọc lệch context là 404.
     */
    private String resolveReadMerchant(PromotionWorkingContext context, String merchantFilter) {
        String filter = merchantFilter == null || merchantFilter.isBlank()
                ? null : merchantFilter.trim();
        if (context.isGroup()) {
            if (filter == null) {
                return null;
            }
            if (organizationBranches == null
                    || !organizationBranches.findActiveMerchantIdsInGroup(context.groupId())
                            .contains(filter)) {
                throw notFoundMerchant();
            }
            return filter;
        }
        if (filter != null && !filter.equals(context.merchantId())) {
            throw notFoundMerchant();
        }
        return context.merchantId();
    }

    private static BusinessException notFoundMerchant() {
        return new BusinessException(
                "Không tìm thấy Chuỗi Kinh Doanh trong ngữ cảnh này.",
                HttpStatus.NOT_FOUND, "PROMOTION_MERCHANT_NOT_FOUND");
    }

    private static BusinessException notFoundPromotion(String id) {
        return new BusinessException(
                "Không tìm thấy chương trình khuyến mãi: " + id,
                HttpStatus.NOT_FOUND, "PROMOTION_NOT_FOUND");
    }

    private static BusinessException notFoundStore() {
        return new BusinessException(
                "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                HttpStatus.NOT_FOUND, "PROMOTION_STORE_NOT_FOUND");
    }

    /** Hạ tầng ghi bắt buộc: thiếu bean thì fail-closed 503, không ghi thiếu khóa/audit. */
    private void requireWriteInfra() {
        if (promotionWriteSupport == null || promotionAuditWriter == null
                || merchantQueryApi == null) {
            throw new BusinessException(
                    "Dịch vụ khuyến mãi chưa sẵn sàng để ghi; thử lại sau.",
                    HttpStatus.SERVICE_UNAVAILABLE, "PROMOTION_PROVIDER_UNAVAILABLE");
        }
    }

    /**
     * Quyền đọc ở service: Hệ Thống đọc Chuỗi con dựa trên
     * RequirePermission ở controller + đối chiếu nhánh (khuôn
     * Pricing 2b, actor Hệ Thống không thuộc Chuỗi con nên không
     * qua được PricingTargetAccess theo merchantId); Chuỗi/Điểm
     * kiểm tra lại đủ một mã đọc theo đúng tenant/Điểm.
     */
    private void requireReadPermission(PromotionWorkingContext context,
            String merchantId, String storeId) {
        if (context.isGroup()) {
            return;
        }
        pricingAccess.requireAny(READ_ACTIONS, "PROMOTION", null, merchantId,
                context.isStore() ? context.storeId() : storeId);
    }

    /** Quyền ghi theo từng Điểm đích (phạm vi Chuỗi kiểm tra ở cấp Chuỗi). */
    private void requireWritePermission(String merchantId, PromotionScopeType scopeType,
            List<String> storeIds, List<String> actions, String promotionId) {
        if (scopeType == PromotionScopeType.STORE && storeIds != null
                && !storeIds.isEmpty()) {
            for (String storeId : storeIds) {
                pricingAccess.requireAny(actions, "PROMOTION", promotionId,
                        merchantId, storeId);
            }
        } else {
            pricingAccess.requireAny(actions, "PROMOTION", promotionId,
                    merchantId, null);
        }
    }

    /** Thăm dò quyền ghi cấp Chuỗi để tính cờ DTO; chỉ Chuỗi mới có cờ ghi. */
    private WritePermissions writePermissions(PromotionWorkingContext context,
            String merchantId) {
        if (!context.isMerchant()) {
            return WritePermissions.NONE;
        }
        return new WritePermissions(
                probe(CREATE_ACTIONS, merchantId),
                probe(UPDATE_ACTIONS, merchantId),
                probe(DELETE_ACTIONS, merchantId));
    }

    private boolean probe(List<String> actions, String merchantId) {
        try {
            pricingAccess.requireAny(actions, "PROMOTION", null, merchantId, null);
            return true;
        } catch (BusinessException denied) {
            return false;
        }
    }

    // =====================================================================
    // Validate yêu cầu ghi
    // =====================================================================

    /**
     * Validate cú pháp + luật ghi Đợt 5: STACKING/BUY_X_GET_Y 400,
     * unit_code bắt buộc tường minh, trùng product+unit 400,
     * PERCENT_OFF vượt trần 50% khi không tập trung 400 ngay lúc
     * ghi, concentratedProgram bắt buộc legalReference. Chưa chạm
     * DB ở bước này; product/unit ACTIVE FOR SHARE ở bước khóa.
     */
    static ValidatedRequest validateRequest(PromotionRequest request) {
        if (request == null || request.getName() == null
                || request.getName().isBlank()
                || request.getName().trim().length() > 160
                || request.getScopeType() == null
                || request.getStartsAt() == null || request.getEndsAt() == null
                || !request.getStartsAt().isBefore(request.getEndsAt())
                || (request.getDescription() != null
                        && request.getDescription().length() > 500)) {
            throw new BusinessException(
                    "Thông tin chương trình khuyến mãi không hợp lệ: tên 1..160 ký tự, "
                            + "phạm vi và khoảng thời gian [startsAt, endsAt) bắt buộc.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_REQUEST");
        }
        PromotionConflictPolicy policy = Objects.requireNonNullElse(
                request.getConflictPolicy(), PromotionConflictPolicy.BEST_PRICE);
        if (policy == PromotionConflictPolicy.STACKING) {
            throw new BusinessException(
                    "Không hỗ trợ cộng dồn khuyến mãi (STACKING); chọn BEST_PRICE "
                            + "hoặc PRIORITY.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_STACKING_NOT_ALLOWED");
        }
        int priority = Objects.requireNonNullElse(request.getPriority(), 0);
        if (priority < 0 || (request.getStackingGroup() != null
                && !request.getStackingGroup().isBlank())) {
            throw new BusinessException(
                    "priority phải không âm và không dùng stackingGroup khi "
                            + "không cộng dồn khuyến mãi.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_POLICY");
        }
        List<String> storeIds = normalizeStoreIds(request);
        boolean concentrated = Boolean.TRUE.equals(request.getConcentratedProgram());
        String legalReference = normalizeLegalReference(concentrated,
                request.getLegalReference());
        if (request.getBudgetAmount() != null
                && request.getBudgetAmount().signum() < 0) {
            throw new BusinessException(
                    "Ngân sách khuyến mãi không được âm.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_BUDGET");
        }
        List<ItemData> items = validateItems(request.getItems(), concentrated);
        return new ValidatedRequest(request.getName().trim(),
                request.getDescription(), request.getScopeType(), policy, priority,
                Promotion.toInstant(request.getStartsAt()),
                Promotion.toInstant(request.getEndsAt()),
                storeIds, items, concentrated, legalReference,
                request.getBudgetAmount(),
                normalizeReason(request.getReason(), false));
    }

    private static List<String> normalizeStoreIds(PromotionRequest request) {
        List<String> raw = request.getStoreIds();
        if (request.getScopeType() == PromotionScopeType.MERCHANT) {
            if (raw != null && raw.stream().anyMatch(id -> id != null && !id.isBlank())) {
                throw new BusinessException(
                        "Chương trình phạm vi Chuỗi Kinh Doanh không khai danh sách "
                                + "Điểm; chọn phạm vi Điểm Kinh Doanh nếu chỉ áp một số Điểm.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_SCOPE_MISMATCH");
            }
            return List.of();
        }
        if (raw == null || raw.isEmpty()) {
            throw new BusinessException(
                    "Chương trình phạm vi Điểm Kinh Doanh bắt buộc chọn ít nhất một Điểm.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_STORE_REQUIRED");
        }
        List<String> storeIds = new ArrayList<>();
        for (String storeId : raw) {
            if (storeId == null || storeId.isBlank()) {
                throw new BusinessException(
                        "Danh sách Điểm Kinh Doanh chứa mã rỗng.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_STORES");
            }
            storeIds.add(storeId.trim());
        }
        if (new LinkedHashSet<>(storeIds).size() != storeIds.size()) {
            throw new BusinessException(
                    "Danh sách Điểm Kinh Doanh bị trùng.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_STORES");
        }
        Collections.sort(storeIds);
        return List.copyOf(storeIds);
    }

    static List<ItemData> validateItems(List<PromotionItemRequest> requests,
            boolean concentratedProgram) {
        if (requests == null || requests.isEmpty()) {
            throw new BusinessException(
                    "Chương trình khuyến mãi bắt buộc có ít nhất một sản phẩm/đơn vị.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_NO_ITEMS");
        }
        List<ItemData> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (PromotionItemRequest item : requests) {
            if (item == null || item.getMerchantProductId() == null
                    || item.getMerchantProductId().isBlank()) {
                throw new BusinessException(
                        "Sản phẩm trong chương trình khuyến mãi không được để trống.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_PRODUCT");
            }
            String productId = item.getMerchantProductId().trim();
            String unitCode = PricingUnitResolver.normalize(item.getUnitCode());
            if (unitCode == null) {
                throw new BusinessException(
                        "Đơn vị bán (unitCode) bắt buộc tường minh cho sản phẩm "
                                + productId + "; không áp dụng mọi đơn vị.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_UNIT_REQUIRED");
            }
            if (!seen.add(productId + "|" + unitCode)) {
                throw new BusinessException(
                        "Sản phẩm " + productId + " đơn vị " + unitCode
                                + " bị trùng trong chương trình.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_DUPLICATE_ITEM");
            }
            if (item.getPricingMethod() == PromotionPricingMethod.BUY_X_GET_Y) {
                throw new BusinessException(
                        "Phương thức mua X tặng Y (BUY_X_GET_Y) chưa được mở; chọn "
                                + "FIXED_PRICE, PERCENT_OFF hoặc AMOUNT_OFF.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_METHOD_NOT_ALLOWED");
            }
            BigDecimal minQuantity = item.getMinQuantity() != null
                    ? item.getMinQuantity() : BigDecimal.ONE;
            try {
                PromotionMath.validate(item.getPricingMethod(), item.getValue(),
                        minQuantity);
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException(
                        "Giá trị khuyến mãi của sản phẩm " + productId
                                + " không hợp lệ (không âm, PERCENT_OFF tối đa 100, "
                                + "số lượng tối thiểu lớn hơn 0).",
                        HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_RULE");
            }
            if (!concentratedProgram
                    && item.getPricingMethod() == PromotionPricingMethod.PERCENT_OFF
                    && item.getValue().compareTo(BigDecimal.valueOf(50)) > 0) {
                throw exceedsLegalCap(productId, unitCode);
            }
            items.add(new ItemData(productId, unitCode, item.getPricingMethod(),
                    item.getValue(), minQuantity));
        }
        return List.copyOf(items);
    }

    private static BusinessException exceedsLegalCap(String productId, String unitCode) {
        return new BusinessException(
                "Mức giảm của sản phẩm " + productId + " đơn vị " + unitCode
                        + " vượt trần 50% giá bán ngay trước khuyến mãi; chỉ chương "
                        + "trình khuyến mãi tập trung kèm căn cứ pháp lý mới được vượt trần.",
                HttpStatus.BAD_REQUEST, "PROMOTION_EXCEEDS_LEGAL_CAP");
    }

    /** legalReference: tập trung bắt buộc 1..500 sau trim, khớp DB CHECK V5_147. */
    static String normalizeLegalReference(boolean concentratedProgram, String raw) {
        String legal = raw == null ? null : raw.trim();
        if (legal != null && legal.isEmpty()) {
            legal = null;
        }
        if (legal != null && legal.length() > 500) {
            throw new BusinessException(
                    "Căn cứ pháp lý tối đa 500 ký tự.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_LEGAL_REFERENCE_INVALID");
        }
        if (concentratedProgram && legal == null) {
            throw new BusinessException(
                    "Chương trình khuyến mãi tập trung bắt buộc khai căn cứ pháp lý "
                            + "(legalReference).",
                    HttpStatus.BAD_REQUEST, "PROMOTION_LEGAL_REFERENCE_REQUIRED");
        }
        return legal;
    }

    /** reason: CANCEL bắt buộc 1..500 sau trim, còn lại tùy chọn tối đa 500. */
    static String normalizeReason(String raw, boolean required) {
        String reason = raw == null ? null : raw.trim();
        if (reason != null && reason.isEmpty()) {
            reason = null;
        }
        if (required && reason == null) {
            throw new BusinessException(
                    "Bắt buộc nhập lý do hủy chương trình khuyến mãi (1..500 ký tự).",
                    HttpStatus.BAD_REQUEST, "PROMOTION_REASON_REQUIRED");
        }
        if (reason != null && reason.length() > 500) {
            throw new BusinessException(
                    "Lý do tối đa 500 ký tự.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_REASON_INVALID");
        }
        return reason;
    }

    /** Điểm đích phải thuộc đúng Chuỗi và đang ACTIVE; ngoài Chuỗi 404. */
    private void validateStores(String merchantId, List<String> storeIds) {
        for (String storeId : storeIds) {
            if (!merchantQueryApi.isStoreActive(merchantId, storeId)) {
                throw notFoundStore();
            }
        }
    }

    /** Khóa Product FOR SHARE tăng dần + xác minh product/unit ACTIVE đúng Chuỗi. */
    private void lockProducts(String merchantId, Collection<ItemData> items) {
        List<ProductCatalogQueryApi.ProductUomKey> keys = items.stream()
                .map(item -> new ProductCatalogQueryApi.ProductUomKey(
                        item.productId(), item.unitCode()))
                .toList();
        pricingUnitResolver.validateProductUnits(merchantId, keys);
    }

    private static List<ItemData> toItemData(List<PromotionItem> items) {
        return items.stream()
                .map(item -> new ItemData(item.getMerchantProductId(),
                        PricingUnitResolver.normalize(item.getUnitCode()),
                        item.getPricingMethod(), item.getValue(),
                        item.getMinQuantity()))
                .toList();
    }

    /**
     * Khóa một chương trình đã tồn tại đúng thứ tự binding: Product
     * FOR SHARE (khi {@code lockProductRows}, tức ghi nội dung/
     * publish/clone; cancel/delete không chặn vì sản phẩm ngừng
     * ACTIVE) → advisory lock theo scopeKey cũ/mới tăng dần → hàng
     * Promotion FOR UPDATE → đọc lại items/stores sau khóa. Chuỗi
     * anh em trả 404 như không tồn tại. Sau khi giành khóa hàng,
     * clear persistence context để không đọc trạng thái/version cũ
     * từ trước lúc chờ khóa; khóa DB của transaction vẫn giữ nguyên.
     */
    private LockedPromotion lockExisting(String merchantId, String id,
            Collection<ItemData> productKeysToLock, Collection<String> scopeKeys) {
        Promotion existing = promotionRepository.findById(id)
                .orElseThrow(() -> notFoundPromotion(id));
        if (!merchantId.equals(existing.getMerchantId())) {
            throw notFoundPromotion(id);
        }
        if (productKeysToLock != null && !productKeysToLock.isEmpty()) {
            lockProducts(merchantId, productKeysToLock);
        }
        promotionWriteSupport.advisoryLockAll(scopeKeys);
        promotionRepository.lockByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> notFoundPromotion(id));
        if (entityManager != null) {
            entityManager.clear();
        }
        Promotion locked = promotionRepository.findByIdAndMerchantId(id, merchantId)
                .orElseThrow(() -> notFoundPromotion(id));
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(id);
        List<String> storeIds = sortedStoreIds(id);
        return new LockedPromotion(locked, items, storeIds,
                snapshot(locked, storeIds, items));
    }

    private List<String> sortedStoreIds(String promotionId) {
        List<String> storeIds = promotionStoreRepository
                .findByPromotionId(promotionId).stream()
                .map(PromotionStore::getStoreId)
                .sorted()
                .toList();
        return storeIds;
    }

    private Promotion findVisible(String merchantId, String id) {
        Promotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> notFoundPromotion(id));
        if (!merchantId.equals(promotion.getMerchantId())) {
            throw notFoundPromotion(id);
        }
        return promotion;
    }

    /** Điểm đọc chỉ thấy chương trình áp cho chính Điểm mình; còn lại 404. */
    private void requireVisibleToContext(PromotionWorkingContext context,
            Promotion promotion, List<String> storeIds) {
        if (context.isStore()
                && promotion.getScopeType() == PromotionScopeType.STORE
                && !storeIds.contains(context.storeId())) {
            throw notFoundPromotion(promotion.getId());
        }
    }

    private void saveItemsAndStores(Promotion promotion, ValidatedRequest validated) {
        for (String storeId : validated.storeIds()) {
            promotionStoreRepository.save(PromotionStore.builder()
                    .promotionId(promotion.getId())
                    .merchantId(promotion.getMerchantId())
                    .storeId(storeId)
                    .build());
        }
        for (ItemData item : validated.items()) {
            promotionItemRepository.save(PromotionItem.builder()
                    .promotionId(promotion.getId())
                    .merchantProductId(item.productId())
                    .unitCode(item.unitCode())
                    .pricingMethod(item.pricingMethod())
                    .value(item.value())
                    .minQuantity(item.minQuantity())
                    .build());
        }
    }

    // =====================================================================
    // Tạo / sửa nháp
    // =====================================================================

    @Transactional
    public PromotionResponse createPromotion(PromotionRequest request) {
        return createPromotion(request, null, null);
    }

    /** Tạo chương trình DRAFT ở cấp Chuỗi Kinh Doanh; Hệ Thống/Điểm ghi 403. */
    @Transactional
    public PromotionResponse createPromotion(PromotionRequest request,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        ValidatedRequest validated = validateRequest(request);
        validateStores(merchantId, validated.storeIds());
        requireWritePermission(merchantId, validated.scopeType(),
                validated.storeIds(), CREATE_ACTIONS, null);
        lockProducts(merchantId, validated.items());
        promotionWriteSupport.advisoryLock(PromotionWriteSupport.scopeKey(
                merchantId, validated.scopeType(), validated.storeIds()));

        Promotion promotion = Promotion.builder()
                .merchantId(merchantId)
                .name(validated.name())
                .description(validated.description())
                .scopeType(validated.scopeType())
                .conflictPolicy(validated.conflictPolicy())
                .priority(validated.priority())
                .stackingGroup(null)
                .startsAt(validated.startsAt())
                .endsAt(validated.endsAt())
                .concentratedProgram(validated.concentratedProgram())
                .legalReference(validated.legalReference())
                .budgetAmount(validated.budgetAmount())
                .budgetClaimedAmount(BigDecimal.ZERO)
                .status(PromotionStatus.DRAFT)
                .createdByMembershipId(context.membershipId())
                .updatedByMembershipId(context.membershipId())
                .build();
        Promotion saved = promotionRepository.saveAndFlush(promotion);
        saveItemsAndStores(saved, validated);
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(saved.getId());
        String correlationId = UUID.randomUUID().toString();
        promotionAuditWriter.record(merchantId, saved.getId(), "CREATE",
                context.membershipId(), context, null,
                snapshot(saved, validated.storeIds(), items),
                validated.reason(), correlationId);
        log.info("Chuỗi {} tạo chương trình khuyến mãi {} [{}] DRAFT",
                merchantId, saved.getName(), saved.getId());
        return mapToResponse(saved, validated.storeIds(), items, context,
                writePermissions(context, merchantId), storeNames(validated.storeIds()));
    }

    @Transactional
    public PromotionResponse updatePromotion(String id, PromotionRequest request) {
        return updatePromotion(id, request, null, null);
    }

    /**
     * Sửa chương trình DRAFT (expectedVersion trong body bắt buộc).
     * PUBLISHED/CANCELLED sửa 409: hủy kèm lý do rồi nhân bản DRAFT
     * mới thay vì sửa tại chỗ.
     */
    @Transactional
    public PromotionResponse updatePromotion(String id, PromotionRequest request,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        ValidatedRequest validated = validateRequest(request);
        validateStores(merchantId, validated.storeIds());
        Promotion existing = findVisible(merchantId, id);
        List<String> existingStoreIds = sortedStoreIds(id);
        List<PromotionItem> existingItems = promotionItemRepository.findByPromotionId(id);
        requireWritePermission(merchantId, existing.getScopeType(),
                existingStoreIds, UPDATE_ACTIONS, id);
        requireWritePermission(merchantId, validated.scopeType(),
                validated.storeIds(), UPDATE_ACTIONS, id);

        // Khóa Product hợp của item cũ + mới (tăng dần trong resolver),
        // rồi advisory scope cũ + mới tăng dần, rồi hàng Promotion.
        List<ItemData> productKeys = new ArrayList<>(toItemData(existingItems).stream()
                .filter(item -> item.unitCode() != null)
                .toList());
        productKeys.addAll(validated.items());
        LockedPromotion locked = lockExisting(merchantId, id, productKeys, List.of(
                PromotionWriteSupport.scopeKey(merchantId, existing.getScopeType(),
                        existingStoreIds),
                PromotionWriteSupport.scopeKey(merchantId, validated.scopeType(),
                        validated.storeIds())));
        Promotion promotion = locked.promotion();
        PromotionWriteSupport.requireExpectedVersion(
                request.getExpectedVersion(), promotion.getVersion());
        if (promotion.getStatus() != PromotionStatus.DRAFT) {
            throw notDraft(promotion);
        }
        if (validated.budgetAmount() != null && promotion.getBudgetClaimedAmount() != null
                && validated.budgetAmount().compareTo(promotion.getBudgetClaimedAmount()) < 0) {
            throw new BusinessException(
                    "Ngân sách khuyến mãi không được thấp hơn phần đã claim ("
                            + promotion.getBudgetClaimedAmount() + ").",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_BUDGET");
        }

        promotion.setName(validated.name());
        promotion.setDescription(validated.description());
        promotion.setScopeType(validated.scopeType());
        promotion.setConflictPolicy(validated.conflictPolicy());
        promotion.setPriority(validated.priority());
        promotion.setStackingGroup(null);
        promotion.setStartsAt(validated.startsAt());
        promotion.setEndsAt(validated.endsAt());
        promotion.setConcentratedProgram(validated.concentratedProgram());
        promotion.setLegalReference(validated.legalReference());
        if (validated.budgetAmount() != null) {
            promotion.setBudgetAmount(validated.budgetAmount());
        }
        promotion.setUpdatedByMembershipId(context.membershipId());
        Promotion saved = promotionRepository.saveAndFlush(promotion);

        promotionItemRepository.deleteByPromotionId(id);
        promotionItemRepository.flush();
        promotionStoreRepository.deleteByPromotionId(id);
        promotionStoreRepository.flush();
        saveItemsAndStores(saved, validated);
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(id);
        promotionAuditWriter.record(merchantId, id, "UPDATE",
                context.membershipId(), context, locked.beforeSnapshot(),
                snapshot(saved, validated.storeIds(), items),
                validated.reason(), UUID.randomUUID().toString());
        log.info("Chuỗi {} cập nhật chương trình khuyến mãi {}", merchantId, id);
        return mapToResponse(saved, validated.storeIds(), items, context,
                writePermissions(context, merchantId), storeNames(validated.storeIds()));
    }

    private static BusinessException notDraft(Promotion promotion) {
        return new BusinessException(
                promotion.getStatus() == PromotionStatus.PUBLISHED
                        ? "Chương trình đã xuất bản không sửa tại chỗ; hủy kèm lý do "
                                + "rồi nhân bản thành bản nháp mới."
                        : "Chương trình đã hủy không sửa được; nhân bản thành bản nháp mới.",
                HttpStatus.CONFLICT, "PROMOTION_NOT_DRAFT");
    }

    // =====================================================================
    // Publish / cancel / clone / xóa nháp
    // =====================================================================

    @Transactional
    public PromotionResponse publishPromotion(String id) {
        return publishPromotion(id, new PromotionActionRequest(), null, null);
    }

    /**
     * Xuất bản DRAFT → PUBLISHED: expectedVersion bắt buộc, reason
     * tùy chọn. Kiểm tra product/unit ACTIVE FOR SHARE, chặn
     * STACKING/BUY_X_GET_Y dữ liệu cũ, enforce trần 50% Mục 10.3.
     * Xung đột policy với chương trình đang chạy không chặn publish
     * vì comparator toàn cục của engine chọn chương trình thắng.
     */
    @Transactional
    public PromotionResponse publishPromotion(String id, PromotionActionRequest action,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        String reason = normalizeReason(action == null ? null : action.getReason(), false);
        Promotion existing = findVisible(merchantId, id);
        List<String> existingStoreIds = sortedStoreIds(id);
        List<PromotionItem> existingItems = promotionItemRepository.findByPromotionId(id);
        requireWritePermission(merchantId, existing.getScopeType(),
                existingStoreIds, UPDATE_ACTIONS, id);
        LockedPromotion locked = lockExisting(merchantId, id,
                toItemData(existingItems).stream()
                        .filter(item -> item.unitCode() != null)
                        .toList(),
                List.of(PromotionWriteSupport.scopeKey(merchantId,
                        existing.getScopeType(), existingStoreIds)));
        Promotion promotion = locked.promotion();
        PromotionWriteSupport.requireExpectedVersion(
                action == null ? null : action.getExpectedVersion(),
                promotion.getVersion());
        if (promotion.getStatus() != PromotionStatus.DRAFT) {
            throw notDraft(promotion);
        }
        validatePublishable(promotion, locked.items(), locked.storeIds());
        promotion.setStatus(PromotionStatus.PUBLISHED);
        promotion.setUpdatedByMembershipId(context.membershipId());
        Promotion saved = promotionRepository.saveAndFlush(promotion);
        promotionAuditWriter.record(merchantId, id, "PUBLISH",
                context.membershipId(), context, locked.beforeSnapshot(),
                snapshot(saved, locked.storeIds(), locked.items()),
                reason, UUID.randomUUID().toString());
        log.info("Chuỗi {} xuất bản chương trình khuyến mãi {}", merchantId, id);
        return mapToResponse(saved, locked.storeIds(), locked.items(), context,
                writePermissions(context, merchantId), storeNames(locked.storeIds()));
    }

    /**
     * Điều kiện publish ngoài trạng thái/version: item không rỗng,
     * policy/method/unit hợp lệ theo luật ghi Đợt 5, legalReference
     * khi tập trung, trần 50% theo giá hiệu lực toàn phạm vi.
     * Product/unit ACTIVE đã khóa FOR SHARE ở lockExisting; item
     * legacy thiếu unit_code chặn ở đây trước khi tra giá.
     */
    private void validatePublishable(Promotion promotion, List<PromotionItem> items,
            List<String> storeIds) {
        if (promotion.getConflictPolicy() == PromotionConflictPolicy.STACKING) {
            throw new BusinessException(
                    "Không hỗ trợ cộng dồn khuyến mãi (STACKING); nhân bản chương "
                            + "trình với BEST_PRICE hoặc PRIORITY rồi xuất bản bản mới.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_STACKING_NOT_ALLOWED");
        }
        if (items == null || items.isEmpty()) {
            throw new BusinessException(
                    "Chương trình khuyến mãi chưa có sản phẩm/đơn vị nào để xuất bản.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_NO_ITEMS");
        }
        if (promotion.getScopeType() == PromotionScopeType.STORE
                && (storeIds == null || storeIds.isEmpty())) {
            throw new BusinessException(
                    "Chương trình phạm vi Điểm Kinh Doanh chưa chọn Điểm áp dụng.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_STORE_REQUIRED");
        }
        normalizeLegalReference(promotion.isConcentratedProgram(),
                promotion.getLegalReference());
        List<ItemData> itemData = new ArrayList<>();
        for (PromotionItem item : items) {
            String unitCode = PricingUnitResolver.normalize(item.getUnitCode());
            if (unitCode == null) {
                throw new BusinessException(
                        "Sản phẩm " + item.getMerchantProductId()
                                + " chưa có đơn vị bán (unitCode); sửa bản nháp để "
                                + "chọn đơn vị tường minh trước khi xuất bản.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_UNIT_REQUIRED");
            }
            if (item.getPricingMethod() == PromotionPricingMethod.BUY_X_GET_Y) {
                throw new BusinessException(
                        "Phương thức mua X tặng Y (BUY_X_GET_Y) chưa được mở; sửa "
                                + "bản nháp sang FIXED_PRICE, PERCENT_OFF hoặc AMOUNT_OFF.",
                        HttpStatus.BAD_REQUEST, "PROMOTION_METHOD_NOT_ALLOWED");
            }
            itemData.add(new ItemData(item.getMerchantProductId(), unitCode,
                    item.getPricingMethod(), item.getValue(), item.getMinQuantity()));
        }
        validateLegalCapOnPublish(promotion, itemData, storeIds);
    }

    /**
     * Trần giảm 50% lúc publish (Mục 10.3): chương trình tập trung
     * kèm legalReference được miễn; PERCENT_OFF trên 50 chặn ngay;
     * AMOUNT_OFF/FIXED_PRICE tra giá hiệu lực tại max(now, startsAt)
     * toàn phạm vi qua PricingQueryApi — phạm vi Chuỗi gồm tầng
     * Chuỗi (storeId=null) và mọi Điểm đang ACTIVE của Chuỗi, phạm
     * vi Điểm chỉ các Điểm đã chọn. Cặp chưa cấu hình giá chặn
     * PROMOTION_EFFECTIVE_PRICE_REQUIRED, phạm vi nào giảm vượt
     * trần chặn PROMOTION_EXCEEDS_LEGAL_CAP.
     */
    private void validateLegalCapOnPublish(Promotion promotion, List<ItemData> items,
            List<String> storeIds) {
        if (promotion.isConcentratedProgram()) {
            return;
        }
        List<ItemData> pricedItems = items.stream()
                .filter(item -> item.pricingMethod() == PromotionPricingMethod.AMOUNT_OFF
                        || item.pricingMethod() == PromotionPricingMethod.FIXED_PRICE)
                .toList();
        if (pricedItems.isEmpty()) {
            requirePercentWithinCap(items);
            return;
        }
        if (pricingQueryApi == null) {
            throw new BusinessException(
                    "Chưa tra được giá hiệu lực để kiểm tra trần giảm 50%; thử lại sau.",
                    HttpStatus.SERVICE_UNAVAILABLE, "PROMOTION_PRICE_PROVIDER_UNAVAILABLE");
        }
        Instant atTime = Instant.now();
        if (promotion.getStartsAt() != null && promotion.getStartsAt().isAfter(atTime)) {
            atTime = promotion.getStartsAt();
        }
        Set<PricingQueryApi.ProductUnitKey> keys = pricedItems.stream()
                .map(item -> new PricingQueryApi.ProductUnitKey(
                        item.productId(), item.unitCode()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<String> priceScopes = new ArrayList<>();
        Map<PricingQueryApi.StoreProductUnitKey, PricingQueryApi.EffectivePriceView> prices;
        if (promotion.getScopeType() == PromotionScopeType.STORE) {
            priceScopes.addAll(storeIds);
            prices = pricingQueryApi.resolveEffectivePricesForStores(
                    promotion.getMerchantId(), storeIds, keys, atTime);
        } else {
            List<String> activeStoreIds = activeStoreIds(promotion.getMerchantId());
            priceScopes.add(null);
            priceScopes.addAll(activeStoreIds);
            if (activeStoreIds.isEmpty()) {
                // resolveEffectivePricesForStores rỗng trả Map rỗng theo
                // contract; Chuỗi chưa có Điểm thì tra riêng tầng Chuỗi.
                prices = new LinkedHashMap<>();
                pricingQueryApi.resolveEffectivePrices(promotion.getMerchantId(), null,
                        keys, atTime).forEach((key, view) -> prices.put(
                                new PricingQueryApi.StoreProductUnitKey(
                                        null, key.productId(), key.unitCode()),
                                view));
            } else {
                prices = pricingQueryApi.resolveEffectivePricesForStores(
                        promotion.getMerchantId(), activeStoreIds, keys, atTime);
            }
        }
        // Thieu gia hieu luc o bat ky pham vi nao phai bao truoc
        // PROMOTION_EFFECTIVE_PRICE_REQUIRED, khong de loi vuot tran
        // 50% o pham vi khac che mat.
        requireConfiguredPrices(pricedItems, priceScopes, prices);
        requirePercentWithinCap(items);
        checkLegalCapAgainstPrices(pricedItems, priceScopes, prices);
    }

    private static void requirePercentWithinCap(List<ItemData> items) {
        for (ItemData item : items) {
            if (item.pricingMethod() == PromotionPricingMethod.PERCENT_OFF
                    && item.value() != null
                    && item.value().compareTo(BigDecimal.valueOf(50)) > 0) {
                throw exceedsLegalCap(item.productId(), item.unitCode());
            }
        }
    }

    private static void requireConfiguredPrices(List<ItemData> pricedItems,
            List<String> priceScopes,
            Map<PricingQueryApi.StoreProductUnitKey, PricingQueryApi.EffectivePriceView> prices) {
        for (ItemData item : pricedItems) {
            for (String storeId : priceScopes) {
                var key = new PricingQueryApi.StoreProductUnitKey(
                        storeId, item.productId(), item.unitCode());
                var view = prices == null ? null : prices.get(key);
                if (view == null || !view.configured() || view.price() == null) {
                    throw new BusinessException(
                            "Sản phẩm " + item.productId() + " đơn vị " + item.unitCode()
                                    + (storeId == null
                                            ? " chưa cấu hình giá ở cấp Chuỗi Kinh Doanh"
                                            : " chưa cấu hình giá tại Điểm Kinh Doanh " + storeId)
                                    + "; cấu hình giá hiệu lực trước khi xuất bản chương trình.",
                            HttpStatus.BAD_REQUEST, "PROMOTION_EFFECTIVE_PRICE_REQUIRED");
                }
            }
        }
    }

    private List<String> activeStoreIds(String merchantId) {
        if (merchantQueryApi == null) {
            return List.of();
        }
        List<StoreQueryDto> stores = merchantQueryApi.findStoresByMerchantId(merchantId);
        if (stores == null) {
            return List.of();
        }
        return stores.stream()
                .filter(store -> merchantId.equals(store.merchantId())
                        && "ACTIVE".equals(store.status()))
                .map(StoreQueryDto::storeId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    /**
     * Đối chiếu mức giảm danh nghĩa từng item với trần 50% (làm
     * tròn DOWN scale tiền tệ qua PromotionMath) tại từng phạm vi
     * giá. Thiếu giá hiệu lực ở bất kỳ phạm vi nào cũng chặn
     * publish, không suy giá 0.
     */
    static void checkLegalCapAgainstPrices(List<ItemData> pricedItems,
            List<String> priceScopes,
            Map<PricingQueryApi.StoreProductUnitKey, PricingQueryApi.EffectivePriceView> prices) {
        for (ItemData item : pricedItems) {
            for (String storeId : priceScopes) {
                var key = new PricingQueryApi.StoreProductUnitKey(
                        storeId, item.productId(), item.unitCode());
                var view = prices == null ? null : prices.get(key);
                if (view == null || !view.configured() || view.price() == null) {
                    throw new BusinessException(
                            "Sản phẩm " + item.productId() + " đơn vị " + item.unitCode()
                                    + (storeId == null
                                            ? " chưa cấu hình giá ở cấp Chuỗi Kinh Doanh"
                                            : " chưa cấu hình giá tại Điểm Kinh Doanh " + storeId)
                                    + "; cấu hình giá hiệu lực trước khi xuất bản chương trình.",
                            HttpStatus.BAD_REQUEST, "PROMOTION_EFFECTIVE_PRICE_REQUIRED");
                }
                BigDecimal nominal = PromotionMath.nominalUnitDiscount(
                        view.price(), item.pricingMethod(), item.value());
                if (nominal.compareTo(PromotionMath.legalCapDiscount(view.price())) > 0) {
                    throw exceedsLegalCap(item.productId(), item.unitCode());
                }
            }
        }
    }

    @Transactional
    public PromotionResponse cancelPromotion(String id) {
        return cancelPromotion(id, new PromotionActionRequest(), null, null);
    }

    /** Hủy DRAFT/PUBLISHED → CANCELLED: reason bắt buộc, expectedVersion bắt buộc. */
    @Transactional
    public PromotionResponse cancelPromotion(String id, PromotionActionRequest action,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        String reason = normalizeReason(action == null ? null : action.getReason(), true);
        Promotion existing = findVisible(merchantId, id);
        List<String> existingStoreIds = sortedStoreIds(id);
        requireWritePermission(merchantId, existing.getScopeType(),
                existingStoreIds, UPDATE_ACTIONS, id);
        LockedPromotion locked = lockExisting(merchantId, id, List.of(),
                List.of(PromotionWriteSupport.scopeKey(merchantId,
                        existing.getScopeType(), existingStoreIds)));
        Promotion promotion = locked.promotion();
        PromotionWriteSupport.requireExpectedVersion(
                action == null ? null : action.getExpectedVersion(),
                promotion.getVersion());
        if (promotion.getStatus() == PromotionStatus.CANCELLED) {
            throw new BusinessException(
                    "Chương trình khuyến mãi đã hủy trước đó.",
                    HttpStatus.CONFLICT, "PROMOTION_ALREADY_CANCELLED");
        }
        promotion.setStatus(PromotionStatus.CANCELLED);
        promotion.setUpdatedByMembershipId(context.membershipId());
        Promotion saved = promotionRepository.saveAndFlush(promotion);
        promotionAuditWriter.record(merchantId, id, "CANCEL",
                context.membershipId(), context, locked.beforeSnapshot(),
                snapshot(saved, locked.storeIds(), locked.items()),
                reason, UUID.randomUUID().toString());
        log.info("Chuỗi {} hủy chương trình khuyến mãi {}", merchantId, id);
        return mapToResponse(saved, locked.storeIds(), locked.items(), context,
                writePermissions(context, merchantId), storeNames(locked.storeIds()));
    }

    /**
     * Nhân bản chương trình ở bất kỳ trạng thái nào thành DRAFT mới
     * kế thừa cấu hình/items/phạm vi/ngân sách (phần đã claim reset
     * 0). expectedVersion của chương trình gốc bắt buộc; name trong
     * body đặt tên bản mới, vắng thì giữ tên gốc. Nguồn
     * STACKING/BUY_X_GET_Y dữ liệu cũ bị chặn như đường ghi mới.
     */
    @Transactional
    public PromotionResponse clonePromotion(String id, PromotionActionRequest action,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        String reason = normalizeReason(action == null ? null : action.getReason(), false);
        String cloneName = action == null ? null : action.getName();
        if (cloneName != null && (cloneName.isBlank() || cloneName.trim().length() > 160)) {
            throw new BusinessException(
                    "Tên chương trình nhân bản phải từ 1 đến 160 ký tự.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_INVALID_REQUEST");
        }
        Promotion existing = findVisible(merchantId, id);
        List<String> existingStoreIds = sortedStoreIds(id);
        List<PromotionItem> existingItems = promotionItemRepository.findByPromotionId(id);
        requireWritePermission(merchantId, existing.getScopeType(),
                existingStoreIds, UPDATE_ACTIONS, id);
        // Item legacy thiếu unit_code: phân giải đơn vị cơ sở để bản
        // nháp mới luôn có unit_code tường minh, không sao chép wildcard.
        List<ItemData> cloneItems = new ArrayList<>();
        for (PromotionItem item : existingItems) {
            String unitCode = PricingUnitResolver.normalize(item.getUnitCode());
            if (unitCode == null) {
                unitCode = pricingUnitResolver.resolveUnitCode(merchantId,
                        item.getMerchantProductId(), null, null);
            }
            cloneItems.add(new ItemData(item.getMerchantProductId(), unitCode,
                    item.getPricingMethod(), item.getValue(), item.getMinQuantity()));
        }
        LockedPromotion locked = lockExisting(merchantId, id, cloneItems,
                List.of(PromotionWriteSupport.scopeKey(merchantId,
                        existing.getScopeType(), existingStoreIds)));
        Promotion source = locked.promotion();
        PromotionWriteSupport.requireExpectedVersion(
                action == null ? null : action.getExpectedVersion(),
                source.getVersion());
        if (source.getConflictPolicy() == PromotionConflictPolicy.STACKING) {
            throw new BusinessException(
                    "Không hỗ trợ cộng dồn khuyến mãi (STACKING); tạo chương trình "
                            + "mới với BEST_PRICE hoặc PRIORITY thay vì nhân bản.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_STACKING_NOT_ALLOWED");
        }
        // Validate lại item nguồn theo luật ghi mới (BUY_X_GET_Y, trần
        // PERCENT_OFF, trùng product+unit sau khi phân giải đơn vị cơ sở).
        validateItems(cloneItems.stream()
                .map(item -> PromotionItemRequest.builder()
                        .merchantProductId(item.productId())
                        .unitCode(item.unitCode())
                        .pricingMethod(item.pricingMethod())
                        .value(item.value())
                        .minQuantity(item.minQuantity())
                        .build())
                .toList(), source.isConcentratedProgram());

        Promotion clone = Promotion.builder()
                .merchantId(merchantId)
                .name(cloneName != null ? cloneName.trim() : source.getName())
                .description(source.getDescription())
                .scopeType(source.getScopeType())
                .conflictPolicy(source.getConflictPolicy())
                .priority(Objects.requireNonNullElse(source.getPriority(), 0))
                .stackingGroup(null)
                .startsAt(source.getStartsAt())
                .endsAt(source.getEndsAt())
                .concentratedProgram(source.isConcentratedProgram())
                .legalReference(source.getLegalReference())
                .budgetAmount(source.getBudgetAmount())
                .budgetClaimedAmount(BigDecimal.ZERO)
                .status(PromotionStatus.DRAFT)
                .createdByMembershipId(context.membershipId())
                .updatedByMembershipId(context.membershipId())
                .build();
        Promotion saved = promotionRepository.saveAndFlush(clone);
        ValidatedRequest copy = new ValidatedRequest(saved.getName(),
                saved.getDescription(), saved.getScopeType(),
                saved.getConflictPolicy(), saved.getPriority(),
                saved.getStartsAt(), saved.getEndsAt(), locked.storeIds(),
                cloneItems, saved.isConcentratedProgram(),
                saved.getLegalReference(), saved.getBudgetAmount(), reason);
        saveItemsAndStores(saved, copy);
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(saved.getId());
        promotionAuditWriter.record(merchantId, saved.getId(), "CLONE",
                context.membershipId(), context, locked.beforeSnapshot(),
                snapshot(saved, locked.storeIds(), items),
                reason, UUID.randomUUID().toString());
        log.info("Chuỗi {} nhân bản chương trình khuyến mãi {} thành {} DRAFT",
                merchantId, id, saved.getId());
        return mapToResponse(saved, locked.storeIds(), items, context,
                writePermissions(context, merchantId), storeNames(locked.storeIds()));
    }

    /**
     * Xóa cứng bản nháp DRAFT (expectedVersion bắt buộc). Cấm
     * hard-delete PUBLISHED/CANCELLED 409; audit DELETE_DRAFT ghi
     * cùng transaction trước khi xóa để lịch sử còn tra được.
     */
    @Transactional
    public PromotionResponse deleteDraftPromotion(String id, Long expectedVersion,
            String reason, String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        context.requireWritable();
        requireWriteInfra();
        String merchantId = context.merchantId();
        String normalizedReason = normalizeReason(reason, false);
        Promotion existing = findVisible(merchantId, id);
        List<String> existingStoreIds = sortedStoreIds(id);
        requireWritePermission(merchantId, existing.getScopeType(),
                existingStoreIds, DELETE_ACTIONS, id);
        LockedPromotion locked = lockExisting(merchantId, id, List.of(),
                List.of(PromotionWriteSupport.scopeKey(merchantId,
                        existing.getScopeType(), existingStoreIds)));
        Promotion promotion = locked.promotion();
        PromotionWriteSupport.requireExpectedVersion(expectedVersion,
                promotion.getVersion());
        if (promotion.getStatus() != PromotionStatus.DRAFT) {
            throw new BusinessException(
                    "Chỉ xóa được chương trình nháp; chương trình đã xuất bản/đã hủy "
                            + "phải giữ lại để đối soát.",
                    HttpStatus.CONFLICT, "PROMOTION_DELETE_NOT_ALLOWED");
        }
        PromotionResponse response = mapToResponse(promotion, locked.storeIds(),
                locked.items(), context, WritePermissions.NONE,
                storeNames(locked.storeIds()));
        promotionAuditWriter.record(merchantId, id, "DELETE_DRAFT",
                context.membershipId(), context, locked.beforeSnapshot(), null,
                normalizedReason, UUID.randomUUID().toString());
        promotionItemRepository.deleteByPromotionId(id);
        promotionItemRepository.flush();
        promotionStoreRepository.deleteByPromotionId(id);
        promotionStoreRepository.flush();
        promotionRepository.delete(promotion);
        promotionRepository.flush();
        response.setEditable(false);
        response.setPublishable(false);
        response.setCancellable(false);
        response.setCloneable(false);
        response.setDeletable(false);
        response.setDisabledReason("Chương trình nháp đã bị xóa.");
        response.setDisabledReasons(Map.of(
                "editable", "Chương trình nháp đã bị xóa.",
                "publishable", "Chương trình nháp đã bị xóa.",
                "cancellable", "Chương trình nháp đã bị xóa.",
                "cloneable", "Chương trình nháp đã bị xóa.",
                "deletable", "Chương trình nháp đã bị xóa."));
        log.info("Chuỗi {} xóa nháp chương trình khuyến mãi {}", merchantId, id);
        return response;
    }

    // =====================================================================
    // Đọc: danh sách / chi tiết / lịch sử
    // =====================================================================

    @Transactional(readOnly = true)
    public PromotionResponse getPromotionById(String id) {
        return getPromotionById(id, null, null, null);
    }

    /**
     * Chi tiết theo WorkingContext: Hệ Thống phải kèm merchantId
     * của Chuỗi con đã chọn, Điểm chỉ thấy chương trình áp cho
     * chính mình, Chuỗi anh em 404.
     */
    @Transactional(readOnly = true)
    public PromotionResponse getPromotionById(String id, String merchantFilter,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            throw new BusinessException(
                    "Chưa chọn Chuỗi Kinh Doanh để xem chương trình khuyến mãi.",
                    HttpStatus.NOT_FOUND, "PROMOTION_MERCHANT_NOT_SELECTED");
        }
        Promotion promotion = findVisible(merchantId, id);
        List<String> storeIds = sortedStoreIds(id);
        requireVisibleToContext(context, promotion, storeIds);
        requireReadPermission(context, merchantId, null);
        List<PromotionItem> items = promotionItemRepository.findByPromotionId(id);
        return mapToResponse(promotion, storeIds, items, context,
                writePermissions(context, merchantId), storeNames(storeIds));
    }

    @Transactional(readOnly = true)
    public Page<PromotionResponse> searchPromotions(PromotionStatus status,
            PromotionScopeType scopeType, String keyword, Pageable pageable) {
        return searchPromotions(status, scopeType, keyword, null, null, null,
                null, pageable, null, null);
    }

    /**
     * Danh sách theo WorkingContext: tìm literal locate(), lọc
     * status/scope/Điểm áp dụng/khoảng thời gian chồng lấn trước
     * phân trang, page/size giới hạn an toàn qua PricePageables ở
     * controller và chuẩn hóa lại ở đây. Hệ Thống chưa chọn Chuỗi
     * con trả trang rỗng; Điểm chỉ thấy chương trình áp cho chính
     * mình, lọc Điểm khác là 404.
     */
    @Transactional(readOnly = true)
    public Page<PromotionResponse> searchPromotions(PromotionStatus status,
            PromotionScopeType scopeType, String keyword, String storeId,
            Instant fromTime, Instant toTime, String merchantFilter,
            Pageable pageable, String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        Pageable safePageable = PricePageables.normalize(pageable,
                org.springframework.data.domain.Sort.by(
                        org.springframework.data.domain.Sort.Direction.DESC, "createdAt")
                        .and(org.springframework.data.domain.Sort.by("id")));
        if (merchantId == null) {
            return new PageImpl<>(List.of(), safePageable, 0);
        }
        if (fromTime != null && toTime != null && !fromTime.isBefore(toTime)) {
            throw new BusinessException(
                    "Khoảng thời gian lọc không hợp lệ: thời điểm bắt đầu phải "
                            + "trước thời điểm kết thúc.",
                    HttpStatus.BAD_REQUEST, "PROMOTION_TIME_FILTER_INVALID");
        }
        String appliesToStoreId = storeId == null || storeId.isBlank()
                ? null : storeId.trim();
        if (context.isStore()) {
            if (appliesToStoreId != null && !context.storeId().equals(appliesToStoreId)) {
                throw notFoundStore();
            }
            appliesToStoreId = context.storeId();
        } else if (appliesToStoreId != null && merchantQueryApi != null
                && !merchantQueryApi.isStoreActive(merchantId, appliesToStoreId)) {
            throw notFoundStore();
        }
        requireReadPermission(context, merchantId,
                context.isStore() ? context.storeId() : null);
        String literalKeyword = keyword == null || keyword.isBlank()
                ? null : keyword.trim();
        Page<Promotion> page = promotionRepository.search(merchantId, status,
                scopeType, literalKeyword, appliesToStoreId, fromTime, toTime,
                safePageable);
        List<String> promotionIds = page.getContent().stream()
                .map(Promotion::getId).toList();
        Map<String, List<String>> storeMap = promotionIds.isEmpty() ? Map.of()
                : promotionStoreRepository.findByPromotionIdIn(promotionIds).stream()
                        .collect(Collectors.groupingBy(PromotionStore::getPromotionId,
                                Collectors.mapping(PromotionStore::getStoreId,
                                        Collectors.toList())));
        Map<String, List<PromotionItem>> itemMap = promotionIds.isEmpty() ? Map.of()
                : promotionItemRepository.findByPromotionIdIn(promotionIds).stream()
                        .collect(Collectors.groupingBy(PromotionItem::getPromotionId));
        Set<String> allStoreIds = storeMap.values().stream()
                .flatMap(List::stream).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, String> names = storeNames(allStoreIds);
        WritePermissions permissions = writePermissions(context, merchantId);
        return page.map(promotion -> {
            List<String> storeIds = new ArrayList<>(
                    storeMap.getOrDefault(promotion.getId(), List.of()));
            Collections.sort(storeIds);
            return mapToResponse(promotion, storeIds,
                    itemMap.getOrDefault(promotion.getId(), List.of()),
                    context, permissions, names);
        });
    }

    /**
     * Lịch sử thay đổi của một chương trình, cùng phạm vi nhìn như
     * chi tiết; mới nhất trước, phân trang giới hạn an toàn.
     */
    @Transactional(readOnly = true)
    public Page<PromotionHistoryResponse> getPromotionHistory(String id,
            String merchantFilter, Pageable pageable,
            String contextType, String contextId) {
        PromotionWorkingContext context = context(contextType, contextId);
        String merchantId = resolveReadMerchant(context, merchantFilter);
        if (merchantId == null) {
            throw new BusinessException(
                    "Chưa chọn Chuỗi Kinh Doanh để xem lịch sử chương trình khuyến mãi.",
                    HttpStatus.NOT_FOUND, "PROMOTION_MERCHANT_NOT_SELECTED");
        }
        Promotion promotion = findVisible(merchantId, id);
        requireVisibleToContext(context, promotion, sortedStoreIds(id));
        requireReadPermission(context, merchantId, null);
        if (promotionAuditRepository == null) {
            throw new BusinessException(
                    "Lịch sử chương trình khuyến mãi chưa sẵn sàng; thử lại sau.",
                    HttpStatus.SERVICE_UNAVAILABLE, "PROMOTION_PROVIDER_UNAVAILABLE");
        }
        // Ép sort audit (createdAt DESC, auditId): entity audit không
        // có property "id" nên sort caller khai phải bị thay, không giữ.
        Pageable safePageable = PricePageables.fixedSort(pageable,
                PricePageables.auditSort());
        return promotionAuditRepository
                .findByMerchantIdAndPromotionIdOrderByCreatedAtDesc(
                        merchantId, id, safePageable)
                .map(audit -> PromotionHistoryResponse.builder()
                        .auditId(audit.getAuditId())
                        .merchantId(audit.getMerchantId())
                        .promotionId(audit.getPromotionId())
                        .action(audit.getAction())
                        .actorMembershipId(audit.getActorMembershipId())
                        .contextType(audit.getContextType())
                        .contextId(audit.getContextId())
                        .beforeSnapshot(audit.getBeforeSnapshot())
                        .afterSnapshot(audit.getAfterSnapshot())
                        .reason(audit.getReason())
                        .correlationId(audit.getCorrelationId())
                        .createdAt(audit.getCreatedAt())
                        .build());
    }

    // =====================================================================
    // Mapping DTO + snapshot audit
    // =====================================================================

    /** Tên Điểm hiển thị theo lô; ngoài nhánh đọc thì tên null, không lộ tenant khác. */
    private Map<String, String> storeNames(Collection<String> storeIds) {
        if (merchantQueryApi == null || storeIds == null || storeIds.isEmpty()) {
            return Map.of();
        }
        try {
            Map<String, StoreQueryDto> stores =
                    merchantQueryApi.findStoresByIds(new LinkedHashSet<>(storeIds));
            if (stores == null || stores.isEmpty()) {
                return Map.of();
            }
            Map<String, String> names = new LinkedHashMap<>();
            stores.forEach((storeId, store) -> names.put(storeId, store.storeName()));
            return names;
        } catch (RuntimeException ex) {
            log.warn("Không đọc được tên Điểm Kinh Doanh cho chương trình khuyến mãi: {}",
                    ex.getMessage());
            return Map.of();
        }
    }

    private PromotionResponse mapToResponse(Promotion promotion, List<String> storeIds,
            List<PromotionItem> items, PromotionWorkingContext context,
            WritePermissions permissions, Map<String, String> storeNames) {
        List<String> safeStoreIds = storeIds == null ? List.of() : storeIds;
        boolean merchantContext = context != null && context.isMerchant();
        boolean draft = promotion.getStatus() == PromotionStatus.DRAFT;
        boolean cancelled = promotion.getStatus() == PromotionStatus.CANCELLED;
        boolean editable = merchantContext && permissions.update() && draft;
        boolean publishable = merchantContext && permissions.update() && draft;
        boolean cancellable = merchantContext && permissions.update() && !cancelled;
        boolean cloneable = merchantContext && permissions.update();
        boolean deletable = merchantContext && permissions.delete() && draft;

        Map<String, String> disabledReasons = new LinkedHashMap<>();
        String contextReason = context == null ? null : context.disabledReason();
        String noPermissionReason =
                "Bạn không có quyền quản trị chương trình khuyến mãi của Chuỗi Kinh Doanh này.";
        String statusReason = promotion.getStatus() == PromotionStatus.PUBLISHED
                ? "Chương trình đã xuất bản không sửa tại chỗ; hủy kèm lý do rồi nhân bản thành bản nháp mới."
                : "Chương trình đã hủy không sửa được; nhân bản thành bản nháp mới.";
        if (!editable) {
            disabledReasons.put("editable", contextReason != null ? contextReason
                    : !permissions.update() ? noPermissionReason : statusReason);
        }
        if (!publishable) {
            disabledReasons.put("publishable", contextReason != null ? contextReason
                    : !permissions.update() ? noPermissionReason
                    : promotion.getStatus() == PromotionStatus.PUBLISHED
                            ? "Chương trình đã xuất bản."
                            : "Chương trình đã hủy không xuất bản lại được; nhân bản thành bản nháp mới.");
        }
        if (!cancellable) {
            disabledReasons.put("cancellable", contextReason != null ? contextReason
                    : !permissions.update() ? noPermissionReason
                    : "Chương trình đã hủy trước đó.");
        }
        if (!cloneable) {
            disabledReasons.put("cloneable",
                    contextReason != null ? contextReason : noPermissionReason);
        }
        if (!deletable) {
            disabledReasons.put("deletable", contextReason != null ? contextReason
                    : !permissions.delete()
                            ? "Bạn không có quyền xóa chương trình khuyến mãi của Chuỗi Kinh Doanh này."
                            : "Chỉ xóa được chương trình nháp; chương trình đã xuất bản/đã hủy phải giữ lại để đối soát.");
        }

        return PromotionResponse.builder()
                .id(promotion.getId())
                .merchantId(promotion.getMerchantId())
                .name(promotion.getName())
                .description(promotion.getDescription())
                .scopeType(promotion.getScopeType())
                .startsAt(promotion.startsAtLocal())
                .endsAt(promotion.endsAtLocal())
                .startsAtInstant(promotion.getStartsAt())
                .endsAtInstant(promotion.getEndsAt())
                .status(promotion.getStatus())
                .storeIds(safeStoreIds)
                .stores(safeStoreIds.stream()
                        .map(storeId -> PromotionResponse.StoreScope.builder()
                                .storeId(storeId)
                                .storeName(storeNames == null ? null
                                        : storeNames.get(storeId))
                                .build())
                        .toList())
                .items(items == null ? List.of()
                        : items.stream().map(this::mapItemToResponse).toList())
                .createdByMembershipId(promotion.getCreatedByMembershipId())
                .updatedByMembershipId(promotion.getUpdatedByMembershipId())
                .createdAt(promotion.getCreatedAt())
                .updatedAt(promotion.getUpdatedAt())
                .version(promotion.getVersion())
                .conflictPolicy(promotion.getConflictPolicy())
                .priority(Objects.requireNonNullElse(promotion.getPriority(), 0))
                .stackingGroup(promotion.getStackingGroup())
                .concentratedProgram(promotion.isConcentratedProgram())
                .legalReference(promotion.getLegalReference())
                .budgetAmount(promotion.getBudgetAmount())
                .budgetClaimedAmount(promotion.getBudgetClaimedAmount())
                .editable(editable)
                .publishable(publishable)
                .cancellable(cancellable)
                .cloneable(cloneable)
                .deletable(deletable)
                .disabledReason(editable ? null : disabledReasons.get("editable"))
                .disabledReasons(disabledReasons)
                .build();
    }

    private PromotionItemResponse mapItemToResponse(PromotionItem item) {
        return PromotionItemResponse.builder()
                .id(item.getId())
                .promotionId(item.getPromotionId())
                .merchantProductId(item.getMerchantProductId())
                .productId(item.getMerchantProductId())
                .unitCode(item.getUnitCode())
                .pricingMethod(item.getPricingMethod())
                .value(item.getValue())
                .minQuantity(item.getMinQuantity())
                .createdAt(item.getCreatedAt())
                .build();
    }

    /** Snapshot JSON của chương trình cho audit; không chứa dữ liệu Chuỗi khác. */
    static String snapshot(Promotion promotion, List<String> storeIds,
            List<PromotionItem> items) {
        StringBuilder json = new StringBuilder("{");
        appendField(json, "id", promotion.getId(), true);
        appendField(json, "merchantId", promotion.getMerchantId(), false);
        appendField(json, "name", promotion.getName(), false);
        appendField(json, "scopeType", String.valueOf(promotion.getScopeType()), false);
        appendField(json, "status", String.valueOf(promotion.getStatus()), false);
        appendField(json, "conflictPolicy",
                String.valueOf(promotion.getConflictPolicy()), false);
        json.append(",\"priority\":")
                .append(Objects.requireNonNullElse(promotion.getPriority(), 0));
        appendField(json, "startsAt", String.valueOf(promotion.getStartsAt()), false);
        appendField(json, "endsAt", String.valueOf(promotion.getEndsAt()), false);
        json.append(",\"concentratedProgram\":")
                .append(promotion.isConcentratedProgram());
        appendField(json, "legalReference", promotion.getLegalReference(), false);
        json.append(",\"budgetAmount\":").append(numberOrNull(promotion.getBudgetAmount()));
        json.append(",\"budgetClaimedAmount\":")
                .append(numberOrNull(promotion.getBudgetClaimedAmount()));
        json.append(",\"version\":").append(promotion.getVersion());
        json.append(",\"storeIds\":[");
        List<String> safeStoreIds = storeIds == null ? List.of() : storeIds;
        for (int i = 0; i < safeStoreIds.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append('"').append(escapeJson(safeStoreIds.get(i))).append('"');
        }
        json.append("],\"items\":[");
        List<PromotionItem> safeItems = items == null ? List.of() : items;
        for (int i = 0; i < safeItems.size(); i++) {
            PromotionItem item = safeItems.get(i);
            if (i > 0) {
                json.append(',');
            }
            json.append('{');
            appendField(json, "productId", item.getMerchantProductId(), true);
            appendField(json, "unitCode", item.getUnitCode(), false);
            appendField(json, "pricingMethod",
                    String.valueOf(item.getPricingMethod()), false);
            json.append(",\"value\":").append(numberOrNull(item.getValue()));
            json.append(",\"minQuantity\":").append(numberOrNull(item.getMinQuantity()));
            json.append('}');
        }
        json.append("]}");
        return json.toString();
    }

    private static void appendField(StringBuilder json, String name, String value,
            boolean first) {
        if (!first) {
            json.append(',');
        }
        json.append('"').append(name).append("\":");
        if (value == null) {
            json.append("null");
        } else {
            json.append('"').append(escapeJson(value)).append('"');
        }
    }

    private static String numberOrNull(BigDecimal value) {
        return value == null ? "null" : value.toPlainString();
    }

    private static String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder();
        for (char ch : value.toCharArray()) {
            switch (ch) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (ch < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) ch));
                    } else {
                        escaped.append(ch);
                    }
                }
            }
        }
        return escaped.toString();
    }
}
