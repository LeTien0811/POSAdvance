package com.posadvance.platform.product.internal.uom;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import com.posadvance.platform.price.api.PricingBasePriceCommandApi;
import com.posadvance.platform.price.api.PricingQueryApi;
import com.posadvance.platform.product.api.UnitOfMeasureApi;
import com.posadvance.platform.product.internal.entity.Product;
import com.posadvance.platform.product.internal.repository.MerchantProductAssignmentRepository;
import com.posadvance.platform.product.internal.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Nghiệp vụ quản lý Danh mục Đơn vị tính chuẩn (SYSTEM) và Quy đổi đơn vị bán theo Product (Merchant).
 *
 * <p>Phân tách rõ quyền sở hữu:
 * - SYSTEM sở hữu danh mục {@code units_of_measure} và quy đổi đo lường chuẩn (MASS/VOLUME/LENGTH/AREA/TIME).
 * - Merchant chỉ đọc danh mục chuẩn và cấu hình quy đổi đóng gói riêng theo từng Product, không tự tạo unit text tùy ý.
 * - Checkout luôn phân giải conversion từ Backend bằng BigDecimal, tuyệt đối không tin factor client
 *   và không tự nhân giá cơ sở khi đơn vị quy cách chưa cấu hình giá tường minh.</p>
 */
@Service
@RequiredArgsConstructor
public class UnitOfMeasureService implements UnitOfMeasureApi {

    private static final Set<String> ALLOWED_GROUPS = Set.of(
            "COUNT", "PACKAGING", "MASS", "VOLUME", "LENGTH", "AREA", "TIME", "SERVICE");
    private static final Set<String> PHYSICAL_DIMENSIONS = Set.of(
            "MASS", "VOLUME", "LENGTH", "AREA", "TIME");
    private static final BigDecimal MAX_CONVERSION_FACTOR = new BigDecimal("1000000");
    private static final BigDecimal MAX_BASE_QUANTITY = new BigDecimal("999999999999.9999");

    private final UnitOfMeasureStore store;
    private final ProductRepository productRepository;
    private final MerchantProductAssignmentRepository assignmentRepository;
    private final CurrentActorContextProvider actorProvider;
    private final OrganizationBranchApi branches;

    // Đợt 4 Commit 2a: giá đơn vị bán một nguồn qua PricingQueryApi,
    // không đọc product_selling_unit_prices nữa. Field-inject không
    // đổi constructor; PricingQueryApi không phụ thuộc Product nên
    // không vòng bean product <-> price.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private PricingQueryApi pricingQueryApi;

    // Đợt 4 Commit 2b: đường ghi giá đơn vị bán chuyển về một
    // nguồn Pricing (merchant/store base) qua command API của
    // module Price; ObjectProvider tránh vòng bean product<->price
    // lúc khởi tạo (command impl phụ thuộc repository Price).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.beans.factory.ObjectProvider<PricingBasePriceCommandApi>
            pricingBasePriceCommandProvider;

    private PricingBasePriceCommandApi pricingBasePriceCommand() {
        PricingBasePriceCommandApi api = pricingBasePriceCommandProvider == null
                ? null : pricingBasePriceCommandProvider.getIfUnique();
        if (api == null) {
            throw new BusinessException("PRICE_PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return api;
    }

    private PricingQueryApi pricingQuery() {
        if (pricingQueryApi == null) {
            throw new BusinessException("PRICE_PROVIDER_UNAVAILABLE",
                    HttpStatus.SERVICE_UNAVAILABLE);
        }
        return pricingQueryApi;
    }

    /**
     * Ma UOM tao moi toi da 32 ky tu (Dot 3B Commit 2a nang 24 -> 32
     * sau khi base_uom_code varchar(32) va FK selling_unit_code da go
     * o V5_143; ma SYSTEM moi van SYS_, ma Chuoi cam SYS_/trung SYSTEM).
     */
    static final int NEW_CODE_MAX_LENGTH = 32;
    /** Gioi han an toan danh sach chon duoc (selectable) cho 3B. */
    static final int SELECTABLE_LIMIT = 500;

    public record PagedUnits(List<UnitDto> content, long totalElements, int page, int size) {
    }

    public record CreateSystemUnitCommand(
            String code,
            String displayName,
            String symbol,
            String unitGroup,
            Integer decimalPrecision,
            Boolean allowFractional,
            String standardBaseCode,
            BigDecimal standardFactor,
            String description,
            String reason) {

        /** Constructor tuong thich caller cu. */
        public CreateSystemUnitCommand(String code, String displayName, String symbol,
                String unitGroup, Integer decimalPrecision, Boolean allowFractional,
                String standardBaseCode, BigDecimal standardFactor) {
            this(code, displayName, symbol, unitGroup, decimalPrecision, allowFractional,
                    standardBaseCode, standardFactor, null, null);
        }
    }

    public record UpdateSystemUnitCommand(
            Long version,
            Long expectedVersion,
            String displayName,
            String symbol,
            String unitGroup,
            Integer decimalPrecision,
            Boolean allowFractional,
            String standardBaseCode,
            BigDecimal standardFactor,
            String description,
            String reason) {

        /** Constructor tuong thich caller cu (version = expectedVersion). */
        public UpdateSystemUnitCommand(long version, String displayName, String symbol,
                String unitGroup, Integer decimalPrecision, Boolean allowFractional,
                String standardBaseCode, BigDecimal standardFactor) {
            this(version, null, displayName, symbol, unitGroup, decimalPrecision,
                    allowFractional, standardBaseCode, standardFactor, null, null);
        }

        long requireExpectedVersion() {
            Long effective = expectedVersion != null ? expectedVersion : version;
            if (effective == null) {
                throw new BusinessException("EXPECTED_VERSION_REQUIRED",
                        HttpStatus.BAD_REQUEST);
            }
            return effective;
        }
    }

    public record CreateMerchantUnitCommand(
            String code,
            String displayName,
            String symbol,
            String unitGroup,
            Integer decimalPrecision,
            Boolean allowFractional,
            String description,
            String reason) {
    }

    public record UpdateMerchantUnitCommand(
            Long version,
            Long expectedVersion,
            String displayName,
            String symbol,
            String unitGroup,
            Integer decimalPrecision,
            Boolean allowFractional,
            String description,
            String reason) {

        long requireExpectedVersion() {
            Long effective = expectedVersion != null ? expectedVersion : version;
            if (effective == null) {
                throw new BusinessException("EXPECTED_VERSION_REQUIRED",
                        HttpStatus.BAD_REQUEST);
            }
            return effective;
        }
    }

    public record UpsertProductConversionCommand(
            String sellingUnitCode,
            BigDecimal conversionFactor,
            String status,
            Long version) {
    }

    // --- System Portal Unit Catalogue Management (SYSTEM-owned only) ---
    // Dot 3A Commit 2a: bo header X-Admin-Scope/X-System-Membership-Id
    // tu khai; actor mien SYSTEM do provider xac minh, quyen
    // SYSTEM_UOM_READ/MANAGE song song legacy SYSTEM_UNIT_MANAGEMENT
    // chot o @RequirePermission tren controller, service chot lai
    // actor SYSTEM fail-closed (khuon SystemCategoryApiImpl).

    private CurrentActorContext requireSystemActor() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || actor.membershipId() == null || actor.membershipId().isBlank()) {
            throw new BusinessException("SYSTEM_PERMISSION_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    @Transactional(readOnly = true)
    public PagedUnits listForSystem(String keyword, String unitGroup, String status,
            int page, int size) {
        requireSystemActor();
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);
        List<UnitDto> items = enrichSystemLocked(
                store.searchUnits(keyword, unitGroup, status, validSize, validPage * validSize));
        long total = store.countUnits(keyword, unitGroup, status);
        return new PagedUnits(items, total, validPage, validSize);
    }

    @Transactional(readOnly = true)
    public UnitDependencySummary getUnitDependencies(String code) {
        requireSystemActor();
        String normalized = normalizeCode(code);
        store.findUnit(normalized)
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        return store.unitDependencies(normalized);
    }

    @Transactional
    public UnitDto createSystemUnit(CreateSystemUnitCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireSystemActor();
        String reason = requireSystemReason(cmd.reason());
        String code = normalizeNewCode(cmd.code());
        if (!code.startsWith("SYS_")) {
            throw new BusinessException("UOM_CODE_SYS_PREFIX_REQUIRED",
                    HttpStatus.BAD_REQUEST);
        }
        String displayName = requireNonBlank(cmd.displayName(), 120);
        String symbol = requireNonBlank(cmd.symbol(), 24);
        String group = normalizeGroup(cmd.unitGroup());
        boolean allowFractional = Boolean.TRUE.equals(cmd.allowFractional());
        int precision = cmd.decimalPrecision() == null ? 0 : cmd.decimalPrecision();
        validatePrecision(allowFractional, precision);
        String stdBase = normalizeOptionalCode(cmd.standardBaseCode());
        BigDecimal stdFactor = validateStandardConversion(code, group, stdBase, cmd.standardFactor());
        String description = normalizeDescription(cmd.description());

        if (store.findUnit(code).isPresent()) {
            throw new BusinessException("UOM_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        try {
            store.insertUnit(code, displayName, symbol, group, precision, allowFractional,
                    stdBase, stdFactor, description, actor.membershipId());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("UOM_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        UnitDto created = store.findUnit(code).orElseThrow();
        audit(actor, "SYSTEM", "SYSTEM", null, null, "CREATE", created, null, created, reason);
        return created;
    }

    @Transactional
    public UnitDto updateSystemUnit(String code, UpdateSystemUnitCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireSystemActor();
        String reason = requireSystemReason(cmd.reason());
        long expectedVersion = cmd.requireExpectedVersion();
        String normalized = normalizeCode(code);
        UnitDto existing = store.findUnit(normalized)
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        UnitDependencySummary deps = store.unitDependencies(normalized);

        String displayName = requireNonBlank(cmd.displayName(), 120);
        String symbol = requireNonBlank(cmd.symbol(), 24);
        String group = cmd.unitGroup() == null || cmd.unitGroup().isBlank()
                ? existing.unitGroup() : normalizeGroup(cmd.unitGroup());
        boolean allowFractional = cmd.allowFractional() == null ? existing.allowFractional() : cmd.allowFractional();
        int precision = cmd.decimalPrecision() == null ? existing.decimalPrecision() : cmd.decimalPrecision();
        validatePrecision(allowFractional, precision);

        String stdBase = cmd.standardBaseCode() == null ? existing.standardBaseCode()
                : normalizeOptionalCode(cmd.standardBaseCode());
        BigDecimal stdFactor = cmd.standardFactor() == null && cmd.standardBaseCode() == null
                ? existing.standardFactor()
                : validateStandardConversion(normalized, group, stdBase, cmd.standardFactor());
        String description = cmd.description() == null ? existing.description()
                : normalizeDescription(cmd.description());

        if (deps.inUse()) {
            boolean groupChanged = !existing.unitGroup().equals(group);
            boolean fractionalChanged = existing.allowFractional() != allowFractional;
            boolean baseChanged = !java.util.Objects.equals(existing.standardBaseCode(), stdBase);
            boolean factorChanged = (existing.standardFactor() == null) != (stdFactor == null)
                    || (existing.standardFactor() != null && stdFactor != null
                            && existing.standardFactor().compareTo(stdFactor) != 0);
            if (groupChanged || fractionalChanged || baseChanged || factorChanged) {
                throw new BusinessException("UNIT_DIMENSION_LOCKED_IN_USE", HttpStatus.CONFLICT);
            }
            if (precision < existing.decimalPrecision()) {
                throw new BusinessException("UNIT_PRECISION_LOCKED_IN_USE", HttpStatus.CONFLICT);
            }
            // Tang precision mot chieu toi da 4 khi allowFractional;
            // scale cot so luong Inventory/OrderItem chua audit duoc
            // phia Muse nen gioi han 4 ghi ro trong bao cao, Owner
            // xac nhan scale that truoc khi dung precision cao.
        }

        int updated = store.updateUnit(normalized, expectedVersion, displayName, symbol, group,
                precision, allowFractional, stdBase, stdFactor, description, actor.membershipId());
        if (updated == 0) {
            throw new BusinessException("UNIT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        UnitDto after = store.findUnit(normalized).orElseThrow();
        audit(actor, "SYSTEM", "SYSTEM", null, null, "UPDATE", after, existing, after, reason);
        return after.withFieldsLocked(deps.inUse());
    }

    @Transactional
    public UnitDto changeSystemUnitStatus(String code, String targetStatus,
            Long expectedVersion, String reason) {
        CurrentActorContext actor = requireSystemActor();
        String validReason = requireSystemReason(reason);
        if (expectedVersion == null) {
            throw new BusinessException("EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String normalized = normalizeCode(code);
        String status = normalizeStatus(targetStatus);
        UnitDto existing = store.findUnit(normalized)
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if ("INACTIVE".equals(status) && "ACTIVE".equals(existing.status())) {
            UnitDependencySummary deps = store.unitDependencies(normalized);
            if (deps.inUse()) {
                throw dependencyConflict(deps);
            }
        }
        int updated = store.updateUnitStatus(normalized, expectedVersion, status,
                actor.membershipId());
        if (updated == 0) {
            throw new BusinessException("UNIT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        UnitDto after = store.findUnit(normalized).orElseThrow();
        audit(actor, "SYSTEM", "SYSTEM", null, null, "STATUS_CHANGE", after, existing, after,
                validReason);
        return after;
    }

    // --- Merchant Portal UOM hai lop (Dot 3A Commit 2a) ---

    /**
     * Danh sach quan tri GET /api/v1/units/manage: source SYSTEM/MERCHANT.
     * GROUP tab doanh nghiep bat buoc chon Chuoi con (merchantId loc,
     * validate thuoc Group), xem ACTIVE + INACTIVE; MERCHANT xem cua
     * chinh minh ACTIVE + INACTIVE; STORE chi ACTIVE. Quyen doc chot o
     * @RequirePermission khop 1-1 menu/route guard FE uom-list.
     */
    @Transactional(readOnly = true)
    public PagedUnits listForManage(String contextType, String contextId, String source,
            String status, String keyword, String unitGroup, String merchantId,
            int page, int size) {
        UomWorkingContext ctx = resolveContext(contextType, contextId);
        String normalizedSource = source == null || source.isBlank()
                ? "MERCHANT" : source.trim().toUpperCase(Locale.ROOT);
        if (!"SYSTEM".equals(normalizedSource) && !"MERCHANT".equals(normalizedSource)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        int validPage = Math.max(0, page);
        int validSize = Math.min(Math.max(1, size), 100);
        String statusFilter = ctx.isStore() ? "ACTIVE"
                : (status == null || status.isBlank() ? null : normalizeStatus(status));
        if ("SYSTEM".equals(normalizedSource)) {
            List<UnitDto> items = enrichSystemLocked(store.searchUnits(
                    keyword, unitGroup, statusFilter, validSize, validPage * validSize));
            return new PagedUnits(items, store.countUnits(keyword, unitGroup, statusFilter),
                    validPage, validSize);
        }
        String targetMerchantId = resolveTargetMerchant(ctx, merchantId);
        List<UnitDto> items = enrichMerchantLocked(targetMerchantId, store.searchMerchantUnits(
                targetMerchantId, keyword, unitGroup, statusFilter,
                validSize, validPage * validSize));
        return new PagedUnits(items, store.countMerchantUnits(
                targetMerchantId, keyword, unitGroup, statusFilter), validPage, validSize);
    }

    @Transactional
    public UnitDto createMerchantUnit(String contextType, String contextId,
            CreateMerchantUnitCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        UomWorkingContext ctx = resolveContext(contextType, contextId);
        ctx.requireWritable();
        String reason = optionalReason(cmd.reason());
        String code = normalizeNewCode(cmd.code());
        if (code.startsWith("SYS_")) {
            throw new BusinessException("UOM_CODE_SYS_PREFIX_FORBIDDEN",
                    HttpStatus.BAD_REQUEST);
        }
        if (store.existsSystemCode(code)) {
            throw new BusinessException("UOM_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        String displayName = requireNonBlank(cmd.displayName(), 120);
        String symbol = requireNonBlank(cmd.symbol(), 24);
        String group = normalizeGroup(cmd.unitGroup());
        boolean allowFractional = Boolean.TRUE.equals(cmd.allowFractional());
        int precision = cmd.decimalPrecision() == null ? 0 : cmd.decimalPrecision();
        validatePrecision(allowFractional, precision);
        String description = normalizeDescription(cmd.description());
        if (store.findMerchantUnit(ctx.merchantId(), code).isPresent()) {
            throw new BusinessException("UOM_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        try {
            store.insertMerchantUnit(UUID.randomUUID().toString(), ctx.merchantId(), code,
                    displayName, symbol, group, precision, allowFractional, description,
                    ctx.membershipId());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("UOM_CODE_ALREADY_EXISTS", HttpStatus.CONFLICT);
        }
        UnitDto created = store.findMerchantUnit(ctx.merchantId(), code).orElseThrow();
        auditMerchant(ctx, "CREATE", null, created, reason);
        return created;
    }

    @Transactional
    public UnitDto updateMerchantUnit(String contextType, String contextId, String code,
            UpdateMerchantUnitCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        UomWorkingContext ctx = resolveContext(contextType, contextId);
        ctx.requireWritable();
        String reason = optionalReason(cmd.reason());
        long expectedVersion = cmd.requireExpectedVersion();
        String normalized = normalizeCode(code);
        UnitDto existing = requireOwnMerchantUnit(ctx, normalized);
        UnitDependencySummary deps = store.merchantUnitDependencies(ctx.merchantId(), normalized);
        String displayName = requireNonBlank(cmd.displayName(), 120);
        String symbol = requireNonBlank(cmd.symbol(), 24);
        String group = cmd.unitGroup() == null || cmd.unitGroup().isBlank()
                ? existing.unitGroup() : normalizeGroup(cmd.unitGroup());
        boolean allowFractional = cmd.allowFractional() == null
                ? existing.allowFractional() : cmd.allowFractional();
        int precision = cmd.decimalPrecision() == null
                ? existing.decimalPrecision() : cmd.decimalPrecision();
        validatePrecision(allowFractional, precision);
        String description = cmd.description() == null ? existing.description()
                : normalizeDescription(cmd.description());
        if (deps.inUse()) {
            if (!existing.unitGroup().equals(group)
                    || existing.allowFractional() != allowFractional) {
                throw new BusinessException("UNIT_DIMENSION_LOCKED_IN_USE", HttpStatus.CONFLICT);
            }
            if (precision < existing.decimalPrecision()) {
                throw new BusinessException("UNIT_PRECISION_LOCKED_IN_USE", HttpStatus.CONFLICT);
            }
        }
        int updated = store.updateMerchantUnit(ctx.merchantId(), normalized, expectedVersion,
                displayName, symbol, group, precision, allowFractional, description,
                ctx.membershipId());
        if (updated == 0) {
            throw new BusinessException("UNIT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        UnitDto after = store.findMerchantUnit(ctx.merchantId(), normalized).orElseThrow();
        auditMerchant(ctx, "UPDATE", existing, after, reason);
        return after.withFieldsLocked(deps.inUse());
    }

    @Transactional
    public UnitDto changeMerchantUnitStatus(String contextType, String contextId, String code,
            String targetStatus, Long expectedVersion, String reason) {
        UomWorkingContext ctx = resolveContext(contextType, contextId);
        ctx.requireWritable();
        String validReason = optionalReason(reason);
        if (expectedVersion == null) {
            throw new BusinessException("EXPECTED_VERSION_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        String normalized = normalizeCode(code);
        String status = normalizeStatus(targetStatus);
        UnitDto existing = requireOwnMerchantUnit(ctx, normalized);
        if ("INACTIVE".equals(status) && "ACTIVE".equals(existing.status())) {
            UnitDependencySummary deps =
                    store.merchantUnitDependencies(ctx.merchantId(), normalized);
            if (deps.inUse()) {
                throw dependencyConflict(deps);
            }
        }
        int updated = store.updateMerchantUnitStatus(ctx.merchantId(), normalized,
                expectedVersion, status, ctx.membershipId());
        if (updated == 0) {
            throw new BusinessException("UNIT_VERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        UnitDto after = store.findMerchantUnit(ctx.merchantId(), normalized).orElseThrow();
        auditMerchant(ctx, "STATUS_CHANGE", existing, after, validReason);
        return after;
    }

    /** Don vi SYSTEM sua qua duong Customer: 403; anh em: 404 anti-enumeration. */
    private UnitDto requireOwnMerchantUnit(UomWorkingContext ctx, String code) {
        Optional<UnitDto> own = store.findMerchantUnit(ctx.merchantId(), code);
        if (own.isPresent()) {
            return own.get();
        }
        if (store.existsSystemCode(code)) {
            throw new BusinessException("UOM_SYSTEM_READ_ONLY", HttpStatus.FORBIDDEN);
        }
        throw new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND);
    }

    private UomWorkingContext resolveContext(String contextType, String contextId) {
        return UomWorkingContext.resolve(actorProvider.current(), contextType, contextId,
                branches);
    }

    private String resolveTargetMerchant(UomWorkingContext ctx, String merchantId) {
        if (!ctx.isGroup()) {
            return ctx.merchantId();
        }
        String target = merchantId == null ? "" : merchantId.trim();
        if (target.isEmpty()) {
            throw new BusinessException("UOM_MERCHANT_FILTER_REQUIRED",
                    HttpStatus.BAD_REQUEST);
        }
        if (!branches.findActiveMerchantIdsInGroup(ctx.groupId()).contains(target)) {
            throw new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return target;
    }

    private List<UnitDto> enrichSystemLocked(List<UnitDto> items) {
        if (items.isEmpty()) {
            return items;
        }
        var locked = store.lockedSystemCodes(items.stream().map(UnitDto::code).toList());
        return items.stream().map(u -> u.withFieldsLocked(locked.contains(u.code()))).toList();
    }

    private List<UnitDto> enrichMerchantLocked(String merchantId, List<UnitDto> items) {
        if (items.isEmpty()) {
            return items;
        }
        var locked = store.lockedMerchantCodes(merchantId,
                items.stream().map(UnitDto::code).toList());
        return items.stream().map(u -> u.withFieldsLocked(locked.contains(u.code()))).toList();
    }

    private BusinessException dependencyConflict(UnitDependencySummary deps) {
        return new BusinessException("UNIT_HAS_DEPENDENCIES", HttpStatus.CONFLICT,
                "UNIT_HAS_DEPENDENCIES",
                Map.of("code", deps.code(),
                        "productBaseCount", deps.productBaseCount(),
                        "conversionCount", deps.conversionCount(),
                        "orderItemCount", deps.orderItemCount(),
                        "totalCount", deps.productBaseCount() + deps.conversionCount()
                                + deps.orderItemCount()));
    }

    private String requireSystemReason(String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty() || trimmed.length() > 500) {
            throw new BusinessException("REASON_REQUIRED", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private String optionalReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        String trimmed = reason.trim();
        if (trimmed.length() > 500) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.length() > 2000) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return trimmed;
    }

    private String normalizeNewCode(String code) {
        // Kiểm tra độ dài trước normalizeCode: regex {1,32} ở đó sẽ
        // chặn mã 33 ký tự bằng INVALID_UNIT_CODE trước khi tới được
        // mã lỗi riêng UOM_CODE_TOO_LONG.
        if (code != null && code.trim().length() > NEW_CODE_MAX_LENGTH) {
            throw new BusinessException("UOM_CODE_TOO_LONG", HttpStatus.BAD_REQUEST);
        }
        return normalizeCode(code);
    }

    private void auditMerchant(UomWorkingContext ctx, String action, UnitDto before,
            UnitDto after, String reason) {
        store.insertUomAudit(ctx.membershipId(), "CUSTOMER", ctx.type(), ctx.contextId(),
                ctx.merchantId(), action, after.code(), "MERCHANT", reason,
                snapshot(before), snapshot(after), correlationId());
    }

    private void audit(CurrentActorContext actor, String domain, String contextType,
            String contextId, String merchantId, String action, UnitDto subject,
            UnitDto before, UnitDto after, String reason) {
        store.insertUomAudit(actor.membershipId(), domain, contextType, contextId, merchantId,
                action, subject.code(), subject.source(), reason,
                snapshot(before), snapshot(after), correlationId());
    }

    private String correlationId() {
        String value = MDC.get("correlationId");
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private String snapshot(UnitDto unit) {
        if (unit == null) {
            return "{}";
        }
        StringBuilder json = new StringBuilder("{");
        appendText(json, "code", unit.code());
        appendText(json, "source", unit.source());
        appendText(json, "displayName", unit.displayName());
        appendText(json, "symbol", unit.symbol());
        appendText(json, "unitGroup", unit.unitGroup());
        appendText(json, "status", unit.status());
        appendText(json, "description", unit.description());
        appendRaw(json, "decimalPrecision", unit.decimalPrecision());
        appendRaw(json, "allowFractional", unit.allowFractional());
        appendRaw(json, "version", unit.version());
        return json.append('}').toString();
    }

    private void appendText(StringBuilder json, String field, String value) {
        if (json.length() > 1) {
            json.append(',');
        }
        json.append('"').append(field).append("\":");
        if (value == null) {
            json.append("null");
        } else {
            json.append('"').append(escapeJson(value)).append('"');
        }
    }

    private void appendRaw(StringBuilder json, String field, Object value) {
        if (json.length() > 1) {
            json.append(',');
        }
        json.append('"').append(field).append("\":")
                .append(value == null ? "null" : value.toString());
    }

    private String escapeJson(String value) {
        StringBuilder escaped = new StringBuilder(value.length());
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

    // --- Merchant Read-Only Catalogue & Legacy Unmapped Units ---

    /**
     * GET /api/v1/units (Dot 3B Commit 2a mo khoa merchant_units):
     * dropdown Product/Multi-UOM tra findActiveSelectableUomsForMerchant
     * (SYSTEM ACTIVE + don vi rieng ACTIVE cua dung Chuoi Kinh Doanh
     * trong WorkingContext). includeInactive=true giu duong lich su:
     * SYSTEM moi trang thai + don vi rieng moi trang thai cua dung
     * Chuoi. keyword/unitGroup loc literal tren danh sach da scope.
     */
    @Transactional(readOnly = true)
    public List<UnitDto> listForMerchant(String keyword, String unitGroup, boolean includeInactive) {
        CurrentActorContext actor = requireMerchantContext();
        return listSelectableForMerchant(actor.merchantId(), keyword, unitGroup, includeInactive);
    }

    /** Ban co header WorkingContext cua tab (GROUP chon Chuoi con, STORE cua Chuoi chu quan). */
    @Transactional(readOnly = true)
    public List<UnitDto> listForMerchant(String contextType, String contextId,
            String keyword, String unitGroup, boolean includeInactive, String merchantId) {
        UomWorkingContext ctx = resolveContext(contextType, contextId);
        String targetMerchantId = ctx.isGroup() && ctx.merchantId() == null
                ? resolveTargetMerchant(ctx, merchantId) : ctx.merchantId();
        return listSelectableForMerchant(targetMerchantId, keyword, unitGroup, includeInactive);
    }

    private List<UnitDto> listSelectableForMerchant(String merchantId, String keyword,
            String unitGroup, boolean includeInactive) {
        List<UnitDto> units;
        if (includeInactive) {
            units = new ArrayList<>(store.searchUnits(null, null, null, SELECTABLE_LIMIT, 0));
            units.addAll(store.searchMerchantUnits(
                    merchantId, null, null, null, SELECTABLE_LIMIT, 0));
        } else {
            units = new ArrayList<>(findActiveSelectableUomsForMerchant(merchantId));
        }
        String needle = keyword == null || keyword.isBlank()
                ? null : keyword.trim().toLowerCase(Locale.ROOT);
        String group = unitGroup == null || unitGroup.isBlank()
                ? null : unitGroup.trim().toUpperCase(Locale.ROOT);
        return units.stream()
                .filter(u -> group == null || group.equals(u.unitGroup()))
                .filter(u -> needle == null
                        || u.code().toLowerCase(Locale.ROOT).contains(needle)
                        || u.displayName().toLowerCase(Locale.ROOT).contains(needle)
                        || u.symbol().toLowerCase(Locale.ROOT).contains(needle)
                        || (u.description() != null
                                && u.description().toLowerCase(Locale.ROOT).contains(needle)))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<UnitOfMeasureStore.LegacyUnmappedProductUnit> listLegacyUnmappedProducts() {
        CurrentActorContext actor = requireMerchantContext();
        return store.findLegacyUnmappedProducts(actor.merchantId());
    }

    // --- Product Unit Conversion CRUD (Merchant-owned per Product) ---

    @Transactional(readOnly = true)
    public List<ProductUnitConversionDto> listProductConversions(String productId, boolean activeOnly) {
        CurrentActorContext actor = requireMerchantContext();
        requireOwnedProduct(actor.merchantId(), productId);
        return store.listConversions(actor.merchantId(), productId.trim(), activeOnly);
    }

    @Transactional
    public ProductUnitConversionDto createProductConversion(String productId, UpsertProductConversionCommand cmd) {
        if (cmd == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantWriteActor();
        Product product = requireOwnedProduct(actor.merchantId(), productId);
        String sellingCode = normalizeCode(cmd.sellingUnitCode());
        // Dot 3B: don vi rieng cua dung Chuoi cung chon duoc (khoa
        // FOR SHARE + ACTIVE + dung pham vi, chong TOCTOU ngung dung).
        UnitDto sellingUnit = lockAndValidateSelectableUom(
                actor.merchantId(), sellingCode, false);
        String baseCode = product.getBaseUomCode() == null ? "" : product.getBaseUomCode().trim().toUpperCase(Locale.ROOT);
        if (sellingCode.equalsIgnoreCase(baseCode)) {
            throw new BusinessException("SELLING_UNIT_SAME_AS_BASE_UNIT", HttpStatus.BAD_REQUEST);
        }
        BigDecimal factor = validateConversionFactor(cmd.conversionFactor());
        String source = resolveConversionSourceAndCheckCompatibility(
                actor.merchantId(), baseCode, sellingUnit, factor);

        if (store.existsConversion(actor.merchantId(), product.getProductId(), sellingCode)) {
            throw new BusinessException("DUPLICATE_PRODUCT_UNIT_CONVERSION", HttpStatus.CONFLICT);
        }
        UUID id;
        try {
            id = store.insertConversion(actor.merchantId(), product.getProductId(), sellingCode,
                    baseCode, factor, source, actor.membershipId());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("DUPLICATE_PRODUCT_UNIT_CONVERSION", HttpStatus.CONFLICT);
        }
        return store.findConversionById(actor.merchantId(), product.getProductId(), id).orElseThrow();
    }

    @Transactional
    public ProductUnitConversionDto updateProductConversion(String productId, UUID conversionId,
            UpsertProductConversionCommand cmd) {
        if (cmd == null || conversionId == null || cmd.version() == null) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantWriteActor();
        Product product = requireOwnedProduct(actor.merchantId(), productId);
        ProductUnitConversionDto existing = store.findConversionById(
                actor.merchantId(), product.getProductId(), conversionId)
                .orElseThrow(() -> new BusinessException("PRODUCT_UNIT_CONVERSION_NOT_FOUND", HttpStatus.NOT_FOUND));

        String nextStatus = cmd.status() == null || cmd.status().isBlank()
                ? existing.status() : normalizeStatus(cmd.status());
        BigDecimal nextFactor = cmd.conversionFactor() == null
                ? existing.conversionFactor() : validateConversionFactor(cmd.conversionFactor());

        UnitDto sellingUnit = findSummariesByCodes(actor.merchantId(),
                List.of(existing.sellingUnitCode()))
                .values().stream().findFirst()
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if ("ACTIVE".equals(nextStatus) && !"ACTIVE".equals(sellingUnit.status())) {
            throw new BusinessException("UNIT_INACTIVE", HttpStatus.CONFLICT);
        }
        resolveConversionSourceAndCheckCompatibility(
                actor.merchantId(), existing.baseUnitCode(), sellingUnit, nextFactor);

        int updated = store.updateConversion(actor.merchantId(), product.getProductId(), conversionId,
                cmd.version(), nextFactor, nextStatus, actor.membershipId());
        if (updated == 0) {
            throw new BusinessException("PRODUCT_UNIT_CONVERSION_CONFLICT", HttpStatus.CONFLICT);
        }
        return store.findConversionById(actor.merchantId(), product.getProductId(), conversionId).orElseThrow();
    }

    /**
     * Cấu hình giá bán tường minh cho đơn vị quy cách (CP-02/CP-03),
     * Đợt 4 Commit 2b chuyển đường ghi về một nguồn Pricing:
     * storeId null = giá base Chuỗi Kinh Doanh, có storeId = giá
     * base riêng Điểm Kinh Doanh thuộc Chuỗi. Không ghi
     * product_selling_unit_prices nữa (bảng cũ chỉ đọc đối soát
     * tới commit dọn). API giữ nguyên chữ ký cho caller/test cũ.
     */
    @Transactional
    public void upsertSellingUnitPrice(String storeId, String productId, String sellingUnitCode,
            BigDecimal salePrice, String currencyCode) {
        CurrentActorContext actor = requireMerchantWriteActor();
        Product product = requireOwnedProduct(actor.merchantId(), productId);
        if (!"ACTIVE".equals(product.getStatus())) {
            throw new BusinessException(
                    "Sản phẩm chưa ở trạng thái đang hoạt động; kích hoạt sản phẩm trước khi cấu hình giá.",
                    HttpStatus.CONFLICT, "PRICE_PRODUCT_INACTIVE");
        }
        String code = normalizeCode(sellingUnitCode);
        lockAndValidateSelectableUom(actor.merchantId(), code, false);
        if (salePrice == null || salePrice.signum() < 0
                || salePrice.stripTrailingZeros().scale() > 4) {
            throw new BusinessException(
                    "Giá bán không được âm và tối đa 4 chữ số thập phân (giá 0 hợp lệ).",
                    HttpStatus.BAD_REQUEST, "PRICE_INVALID");
        }
        if (!store.existsActiveConversion(actor.merchantId(), product.getProductId(), code)) {
            throw new BusinessException(
                    "Đơn vị " + code + " chưa gắn trên sản phẩm hoặc không còn đang hoạt động.",
                    HttpStatus.BAD_REQUEST, "PRICE_UNIT_NOT_ON_PRODUCT");
        }
        String store = storeId == null || storeId.isBlank() ? null : storeId.trim();
        if (store != null) {
            var branch = branches.findActiveStoreBranch(store).orElse(null);
            if (branch == null || !actor.merchantId().equals(branch.merchantId())) {
                throw new BusinessException(
                        "Không tìm thấy Điểm Kinh Doanh thuộc Chuỗi Kinh Doanh này.",
                        HttpStatus.NOT_FOUND, "PRICE_STORE_NOT_FOUND");
            }
        }
        String curr = (currencyCode == null || currencyCode.isBlank())
                ? "VND" : currencyCode.trim().toUpperCase(Locale.ROOT);
        pricingBasePriceCommand().upsertBasePrice(actor.merchantId(), store,
                product.getProductId(), code, salePrice, curr,
                actor.membershipId(), "MERCHANT", actor.merchantId(),
                "Cấu hình giá đơn vị bán qua UOM");
    }

    // --- Public UnitOfMeasureApi Implementation (for Price, Order, Inventory) ---

    @Override
    @Transactional(readOnly = true)
    public Optional<UnitDto> findUnit(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return store.findUnit(code.trim().toUpperCase(Locale.ROOT));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, UnitDto> findSummariesByCodes(String merchantId,
            Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Map.of();
        }
        Map<String, UnitDto> result = new HashMap<>(store.findUnitsByCodes(codes));
        result.putAll(store.findMerchantUnitsByCodes(merchantId, codes));
        return Map.copyOf(result);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, UnitDto> findSystemSummariesByCodes(Collection<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Map.of();
        }
        return Map.copyOf(store.findUnitsByCodes(codes));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UnitDto> findActiveSelectableUomsForMerchant(String merchantId) {
        List<UnitDto> result = new ArrayList<>(store.findActiveSystemUnits(SELECTABLE_LIMIT));
        if (merchantId != null && !merchantId.isBlank()) {
            result.addAll(store.findActiveMerchantUnits(merchantId, SELECTABLE_LIMIT));
        }
        return List.copyOf(result);
    }

    @Override
    @Transactional
    public UnitDto lockAndValidateSelectableUom(String merchantId, String code,
            boolean requireSystemOnly) {
        String normalized = normalizeCode(code);
        Optional<UnitDto> system = store.lockSystemUnitForShare(normalized);
        if (system.isPresent()) {
            requireActive(system.get());
            return system.get();
        }
        if (requireSystemOnly || merchantId == null || merchantId.isBlank()) {
            throw new BusinessException("UNIT_NOT_FOUND", HttpStatus.BAD_REQUEST);
        }
        UnitDto merchantUnit = store.lockMerchantUnitForShare(merchantId, normalized)
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND",
                        HttpStatus.BAD_REQUEST));
        requireActive(merchantUnit);
        return merchantUnit;
    }

    private void requireActive(UnitDto unit) {
        if (!"ACTIVE".equals(unit.status())) {
            throw new BusinessException("UNIT_INACTIVE", HttpStatus.CONFLICT);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveMerchantUomDependencies(String merchantId, String code) {
        UnitDependencySummary deps = merchantUnitDependencies(merchantId, code);
        return deps.productBaseCount() + deps.conversionCount() + deps.orderItemCount();
    }

    @Override
    @Transactional(readOnly = true)
    public UnitDependencySummary merchantUnitDependencies(String merchantId, String code) {
        return store.merchantUnitDependencies(merchantId, normalizeCode(code));
    }

    @Override
    @Transactional(readOnly = true)
    public UnitDto requireActiveCanonicalUnit(String code) {
        String normalized = normalizeCode(code);
        UnitDto unit = store.findUnit(normalized)
                .orElseThrow(() -> new BusinessException("UNIT_NOT_FOUND", HttpStatus.BAD_REQUEST));
        if (!"ACTIVE".equals(unit.status())) {
            throw new BusinessException("UNIT_INACTIVE", HttpStatus.CONFLICT);
        }
        return unit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SellingUnitOptionDto> listSellingUnitOptions(
            String merchantId, String storeId, String productId,
            String baseUnitCode, BigDecimal baseEffectivePrice, String baseCurrencyCode) {
        return listSellingUnitOptionsBatch(merchantId, storeId,
                Map.of(productId, new BaseUnitPriceInput(baseUnitCode, baseEffectivePrice, baseCurrencyCode)))
                .getOrDefault(productId, List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, List<SellingUnitOptionDto>> listSellingUnitOptionsBatch(
            String merchantId, String storeId, Map<String, BaseUnitPriceInput> products) {
        if (products == null || products.isEmpty()) {
            return Map.of();
        }
        List<String> productIds = new ArrayList<>(products.keySet());
        List<String> baseCodes = products.values().stream()
                .map(BaseUnitPriceInput::baseUnitCode)
                .filter(code -> code != null && !code.isBlank())
                .toList();
        // Tom tat don vi hai lop (SYSTEM + rieng dung Chuoi) cho dong
        // base legacy chua co dong quy doi; dong quy doi ACTIVE gom ca
        // dong base doc truc tiep tu product_unit_conversions.
        Map<String, UnitDto> unitMap = findSummariesByCodes(merchantId, baseCodes);
        Map<String, List<ProductUnitConversionDto>> convMap =
                store.listActiveConversionsBatch(merchantId, productIds);
        // Giá đúng từng đơn vị phụ của cả lô trong một lệnh gọi
        // PricingQueryApi (zero N+1); đơn vị cơ sở giữ giá caller cấp.
        List<PricingQueryApi.ProductUnitKey> priceKeys = new ArrayList<>();
        convMap.forEach((pid, conversions) -> conversions.stream()
                .filter(c -> !c.isBase())
                .forEach(c -> priceKeys.add(new PricingQueryApi.ProductUnitKey(
                        pid, c.sellingUnitCode()))));
        Map<PricingQueryApi.ProductUnitKey, PricingQueryApi.EffectivePriceView> priceViews =
                priceKeys.isEmpty() ? Map.of()
                        : pricingQuery().resolveEffectivePrices(
                                merchantId, storeId, priceKeys, null);

        Map<String, List<SellingUnitOptionDto>> result = new HashMap<>();
        for (var entry : products.entrySet()) {
            String productId = entry.getKey();
            BaseUnitPriceInput input = entry.getValue();
            String baseRaw = input.baseUnitCode() == null ? "" : input.baseUnitCode().trim();
            List<ProductUnitConversionDto> conversions =
                    convMap.getOrDefault(productId, List.of());
            boolean hasBaseRow = conversions.stream()
                    .anyMatch(ProductUnitConversionDto::isBase);
            List<SellingUnitOptionDto> options = new ArrayList<>();
            java.util.Set<String> seenCodes = new java.util.HashSet<>();
            if (!hasBaseRow) {
                // Legacy chua backfill dong base: ghep tu baseUnitCode
                // dau vao (duong duy nhat con ghep o Java). Co dong
                // base that thi doc truc tiep o vong lap duoi, khong
                // nhan doi don vi co so.
                UnitDto baseUnit = unitMap.get(baseRaw.toUpperCase(Locale.ROOT));
                options.add(new SellingUnitOptionDto(
                        baseUnit != null ? baseUnit.code() : baseRaw,
                        baseUnit != null ? baseUnit.displayName() : baseRaw,
                        baseUnit != null ? baseUnit.symbol() : baseRaw,
                        BigDecimal.ONE,
                        true,
                        baseUnit != null && baseUnit.allowFractional(),
                        baseUnit != null ? baseUnit.decimalPrecision() : 0,
                        input.baseEffectivePrice(),
                        input.baseCurrencyCode() == null ? "VND" : input.baseCurrencyCode(),
                        input.baseEffectivePrice() != null,
                        null,
                        null));
                seenCodes.add(baseRaw.toUpperCase(Locale.ROOT));
            }
            for (ProductUnitConversionDto conv : conversions) {
                if (!seenCodes.add(conv.sellingUnitCode().toUpperCase(Locale.ROOT))) {
                    continue;
                }
                if (conv.isBase()) {
                    options.add(new SellingUnitOptionDto(
                            conv.sellingUnitCode(),
                            conv.sellingUnitName() != null
                                    ? conv.sellingUnitName() : conv.sellingUnitCode(),
                            conv.sellingUnitSymbol() != null
                                    ? conv.sellingUnitSymbol() : conv.sellingUnitCode(),
                            BigDecimal.ONE,
                            true,
                            conv.allowFractional(),
                            conv.decimalPrecision(),
                            input.baseEffectivePrice(),
                            input.baseCurrencyCode() == null
                                    ? "VND" : input.baseCurrencyCode(),
                            input.baseEffectivePrice() != null,
                            conv.id(),
                            conv.version()));
                    continue;
                }
                PricingQueryApi.EffectivePriceView explicit = priceViews.get(
                        new PricingQueryApi.ProductUnitKey(
                                productId, conv.sellingUnitCode()));
                boolean explicitConfigured = explicit != null && explicit.configured();
                options.add(new SellingUnitOptionDto(
                        conv.sellingUnitCode(),
                        conv.sellingUnitName() != null
                                ? conv.sellingUnitName() : conv.sellingUnitCode(),
                        conv.sellingUnitSymbol() != null
                                ? conv.sellingUnitSymbol() : conv.sellingUnitCode(),
                        conv.conversionFactor(),
                        false,
                        conv.allowFractional(),
                        conv.decimalPrecision(),
                        explicitConfigured ? explicit.price() : null,
                        explicitConfigured ? explicit.currency()
                                : (input.baseCurrencyCode() == null
                                        ? "VND" : input.baseCurrencyCode()),
                        explicitConfigured,
                        conv.id(),
                        conv.version()));
            }
            // Dong base luon dung dau danh sach POS.
            options.sort(java.util.Comparator
                    .comparing(SellingUnitOptionDto::isBaseUnit).reversed()
                    .thenComparing(SellingUnitOptionDto::conversionFactor));
            result.put(productId, options);
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public CheckoutUnitResolution resolveForCheckout(
            String merchantId, String storeId, String productId,
            String baseUnitCode, String requestedSellingUnitCode, BigDecimal sellingQuantity) {
        if (sellingQuantity == null || sellingQuantity.signum() <= 0) {
            throw new BusinessException("INVALID_QUANTITY", HttpStatus.BAD_REQUEST);
        }
        String normalizedBase = baseUnitCode == null ? "" : baseUnitCode.trim();
        String requested = (requestedSellingUnitCode == null || requestedSellingUnitCode.isBlank())
                ? normalizedBase
                : requestedSellingUnitCode.trim();
        String sellingCode = requested.toUpperCase(Locale.ROOT);

        // Doc dong quy doi ACTIVE truc tiep (gom dong base is_base=true
        // va don vi rieng cua Chuoi); khong tu ghep don vi co so o Java
        // khi dong base that ton tai.
        Optional<ProductUnitConversionDto> conversion = sellingCode.isBlank()
                ? Optional.empty()
                : store.findActiveConversionBySellingUnit(merchantId, productId, sellingCode);
        boolean isBase = conversion.map(ProductUnitConversionDto::isBase)
                .orElseGet(() -> requested.equalsIgnoreCase(normalizedBase));
        UnitDto sellingUnit = findSummariesByCodes(merchantId, List.of(sellingCode))
                .values().stream().findFirst().orElse(null);
        if (sellingUnit != null) {
            validateQuantityPrecision(sellingQuantity, sellingUnit);
        }

        if (isBase) {
            BigDecimal baseQty = sellingQuantity.setScale(4, RoundingMode.UNNECESSARY);
            return new CheckoutUnitResolution(
                    normalizedBase,
                    conversion.map(ProductUnitConversionDto::sellingUnitCode)
                            .orElse(normalizedBase),
                    sellingQuantity, BigDecimal.ONE, baseQty,
                    true,
                    conversion.map(ProductUnitConversionDto::id).orElse(null),
                    conversion.map(ProductUnitConversionDto::version).orElse(null),
                    null, null);
        }

        ProductUnitConversionDto conv = conversion
                .orElseThrow(() -> new BusinessException("INVALID_SELLING_UNIT", HttpStatus.BAD_REQUEST));
        if (sellingUnit == null) {
            throw new BusinessException("UNIT_NOT_FOUND", HttpStatus.BAD_REQUEST);
        }
        BigDecimal baseQuantity = sellingQuantity.multiply(conv.conversionFactor());
        if (baseQuantity.signum() <= 0 || baseQuantity.compareTo(MAX_BASE_QUANTITY) > 0) {
            throw new BusinessException("QUANTITY_OVERFLOW", HttpStatus.BAD_REQUEST);
        }
        BigDecimal scaledBaseQty = baseQuantity.setScale(4, RoundingMode.HALF_UP);
        // Khong tu nhan gia co so: bat buoc co gia hieu luc dung don
        // vi tu PricingQueryApi (Dot 4 Commit 2a, mot nguon gia;
        // gia 0 da cau hinh van hop le, chua cau hinh fail-closed).
        var priceKey = new PricingQueryApi.ProductUnitKey(productId, sellingCode);
        PricingQueryApi.EffectivePriceView priceView = pricingQuery()
                .resolveEffectivePrices(merchantId, storeId, List.of(priceKey), null)
                .get(priceKey);
        if (priceView == null || !priceView.configured()) {
            throw new BusinessException("PRICE_NOT_CONFIGURED", HttpStatus.CONFLICT);
        }

        return new CheckoutUnitResolution(
                normalizedBase, sellingCode, sellingQuantity, conv.conversionFactor(), scaledBaseQty,
                false, conv.id(), conv.version(), priceView.price(), priceView.currency(),
                priceView.appliedTier() != null ? priceView.appliedTier().name() : null,
                priceView.priceRuleId(), priceView.version(),
                priceView.startsAt(), priceView.endsAt());
    }

    // --- Validation Helpers ---

    private void validateQuantityPrecision(BigDecimal qty, UnitDto unit) {
        BigDecimal stripped = qty.stripTrailingZeros();
        int fracDigits = Math.max(0, stripped.scale());
        if (!unit.allowFractional() && fracDigits > 0) {
            throw new BusinessException("INVALID_FRACTIONAL_QUANTITY", HttpStatus.BAD_REQUEST);
        }
        if (fracDigits > unit.decimalPrecision()) {
            throw new BusinessException("INVALID_QUANTITY_PRECISION", HttpStatus.BAD_REQUEST);
        }
    }

    private String resolveConversionSourceAndCheckCompatibility(
            String merchantId, String baseUnitCode, UnitDto sellingUnit, BigDecimal factor) {
        Optional<UnitDto> baseOpt = findSummariesByCodes(merchantId,
                List.of(baseUnitCode.toUpperCase(Locale.ROOT)))
                .values().stream().findFirst();
        if (baseOpt.isEmpty()) {
            // Đơn vị cơ sở legacy chưa chuẩn hóa: chỉ cho phép đóng gói PACKAGING/COUNT và không tự ánh xạ đo lường.
            if (PHYSICAL_DIMENSIONS.contains(sellingUnit.unitGroup())) {
                throw new BusinessException("INCOMPATIBLE_UNIT_DIMENSION", HttpStatus.BAD_REQUEST);
            }
            return "MERCHANT_PACKAGING";
        }
        UnitDto baseUnit = baseOpt.get();
        String baseGroup = baseUnit.unitGroup();
        String sellingGroup = sellingUnit.unitGroup();

        // Nếu cả 2 đều là nhóm đo lường vật lý chuẩn -> bắt buộc cùng dimension (không đổi KG sang LITER/HOUR).
        if (PHYSICAL_DIMENSIONS.contains(baseGroup) && PHYSICAL_DIMENSIONS.contains(sellingGroup)) {
            if (!baseGroup.equals(sellingGroup)) {
                throw new BusinessException("INCOMPATIBLE_UNIT_DIMENSION", HttpStatus.BAD_REQUEST);
            }
            return "SYSTEM_STANDARD";
        }
        // Không cho phép quy đổi chiều vật lý (MASS/VOLUME/LENGTH/AREA/TIME) từ đơn vị SERVICE hoặc ngược lại.
        if ("SERVICE".equals(baseGroup) && PHYSICAL_DIMENSIONS.contains(sellingGroup) && !"TIME".equals(sellingGroup)) {
            throw new BusinessException("INCOMPATIBLE_UNIT_DIMENSION", HttpStatus.BAD_REQUEST);
        }
        if ("SERVICE".equals(sellingGroup) && PHYSICAL_DIMENSIONS.contains(baseGroup) && !"TIME".equals(baseGroup)) {
            throw new BusinessException("INCOMPATIBLE_UNIT_DIMENSION", HttpStatus.BAD_REQUEST);
        }
        return "MERCHANT_PACKAGING";
    }

    private BigDecimal validateConversionFactor(BigDecimal factor) {
        // Dot 3B: base la don vi ton kho nho nhat, he so quy doi >= 1.
        if (factor == null || factor.compareTo(BigDecimal.ONE) < 0
                || factor.compareTo(MAX_CONVERSION_FACTOR) > 0) {
            throw new BusinessException("INVALID_CONVERSION_FACTOR", HttpStatus.BAD_REQUEST);
        }
        if (Math.max(0, factor.stripTrailingZeros().scale()) > 6) {
            throw new BusinessException("INVALID_CONVERSION_PRECISION", HttpStatus.BAD_REQUEST);
        }
        return factor;
    }

    private BigDecimal validateStandardConversion(String code, String group, String stdBase, BigDecimal stdFactor) {
        if (stdBase == null && stdFactor == null) {
            return null;
        }
        if (stdBase == null || stdFactor == null || stdFactor.signum() <= 0
                || stdFactor.compareTo(MAX_CONVERSION_FACTOR) > 0 || stdBase.equals(code)) {
            throw new BusinessException("INVALID_STANDARD_CONVERSION", HttpStatus.BAD_REQUEST);
        }
        UnitDto base = store.findUnit(stdBase)
                .orElseThrow(() -> new BusinessException("STANDARD_BASE_UNIT_NOT_FOUND", HttpStatus.BAD_REQUEST));
        if (!base.unitGroup().equals(group)) {
            throw new BusinessException("INCOMPATIBLE_UNIT_DIMENSION", HttpStatus.BAD_REQUEST);
        }
        // Chống vòng lặp đồ thị quy đổi chuẩn (standardBaseCode không được trỏ ngược lại).
        if (base.standardBaseCode() != null && base.standardBaseCode().equals(code)) {
            throw new BusinessException("CIRCULAR_UNIT_CONVERSION", HttpStatus.BAD_REQUEST);
        }
        return stdFactor;
    }

    private void validatePrecision(boolean allowFractional, int precision) {
        if (precision < 0 || precision > 4) {
            throw new BusinessException("INVALID_UNIT_PRECISION", HttpStatus.BAD_REQUEST);
        }
        if (!allowFractional && precision != 0) {
            throw new BusinessException("INVALID_UNIT_PRECISION", HttpStatus.BAD_REQUEST);
        }
    }

    private String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = code.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9_]{1,32}$")) {
            throw new BusinessException("INVALID_UNIT_CODE", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeOptionalCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return normalizeCode(code);
    }

    private String normalizeGroup(String group) {
        if (group == null || group.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = group.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_GROUPS.contains(normalized)) {
            throw new BusinessException("INVALID_UNIT_GROUP", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!"ACTIVE".equals(normalized) && !"INACTIVE".equals(normalized)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }

    private String requireNonBlank(String value, int maxLen) {
        if (value == null || value.isBlank() || value.trim().length() > maxLen) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        return value.trim();
    }

    private CurrentActorContext requireMerchantContext() {
        CurrentActorContext actor = actorProvider.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank()) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private CurrentActorContext requireMerchantWriteActor() {
        CurrentActorContext actor = requireMerchantContext();
        if (actor.membershipId() == null || actor.membershipId().isBlank()
                || "STORE".equals(actor.membershipScope())) {
            throw new BusinessException("PRODUCT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private Product requireOwnedProduct(String merchantId, String productId) {
        if (productId == null || productId.isBlank()) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        Product product = productRepository.findByProductId(productId.trim())
                .orElseThrow(() -> new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!assignmentRepository.existsByMerchantIdAndProductId(merchantId, product.getProductId())) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        return product;
    }
}

