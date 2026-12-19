package com.posadvance.platform.category.internal.service;

import com.posadvance.platform.category.api.CategoryWriteApi;
import com.posadvance.platform.category.api.ProductCategoryAssignmentWriteApi;
import com.posadvance.platform.category.api.dto.ProductCategoryDto;
import com.posadvance.platform.category.internal.entity.ProductCategoryAssignment;
import com.posadvance.platform.category.internal.repository.ProductCategoryAssignmentRepository;
import com.posadvance.platform.product.api.MerchantProductQueryApi;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.utils.CleanNewEntityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
public class ProductCategoryAssignmentWriteApiImpl implements ProductCategoryAssignmentWriteApi {

    private final ProductCategoryAssignmentRepository repository;
    private final CategoryWriteApi categoryWriteApi;
    private final MerchantProductQueryApi merchantProductQueryApi;
    private final CurrentActorContextProvider catProvider;

    @Override
    @Transactional
    public ProductCategoryDto createProductAssignmnent(String productId, String categoryId) {
        if (isNullOrBlank(productId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();
        requireAssignable(actor, productId.trim(), categoryId.trim());
        // CAT-06 / DEC-CAT-01: exactly one current Category per Product.
        if (repository.existsByProductId(productId.trim())) {
            throw new BusinessException("PRODUCT_CATEGORY_ALREADY_ASSIGNED", HttpStatus.CONFLICT);
        }

        ProductCategoryAssignment saved = repository.save(ProductCategoryAssignment.builder()
                .product(productId.trim())
                .categoryId(categoryId.trim())
                .createdById(actor.membershipId())
                .updatedById(actor.membershipId())
                .build());

        return toDto(saved);
    }

    @Override
    @Transactional
    public ProductCategoryDto updateProductAssignmnent(ProductCategoryDto request) {
        if (request == null || isNullOrBlank(request.productCategoryId())) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireMerchantActor();

        ProductCategoryAssignment assignment = repository.findById(request.productCategoryId())
                .orElseThrow(() -> new BusinessException("PRODUCT_CATEGORY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND));
        // The existing link must belong to the actor's merchant product;
        // moving a link must not retarget it to another tenant's product.
        if (!merchantProductQueryApi.existsProduct(actor.merchantId(), assignment.getProduct())) {
            throw new BusinessException("PRODUCT_CATEGORY_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        String targetCategoryId = isNullOrBlank(request.categoryId())
                ? assignment.getCategoryId() : request.categoryId().trim();
        requireAssignable(actor, assignment.getProduct(), targetCategoryId);
        assignment.setCategoryId(targetCategoryId);
        assignment.setUpdatedById(actor.membershipId());

        return toDto(assignment);
    }

    @Override
    @Transactional
    public ProductCategoryDto upsertSystemProductCategory(String productId, String categoryId) {
        if (isNullOrBlank(productId) || isNullOrBlank(categoryId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        CurrentActorContext actor = requireSystemActor();
        String pid = productId.trim();
        String cid = categoryId.trim();
        var existing = repository.findByProductId(pid);
        if (existing.size() > 1) {
            // Du lieu ban nhieu assignment: fail-closed, khong tu sua.
            throw new BusinessException(
                    "PRODUCT_CATEGORY_ASSIGNMENT_DUPLICATED", HttpStatus.CONFLICT);
        }
        if (existing.isEmpty()) {
            return toDto(repository.save(ProductCategoryAssignment.builder()
                    .product(pid)
                    .categoryId(cid)
                    .createdById(actor.membershipId())
                    .updatedById(actor.membershipId())
                    .build()));
        }
        ProductCategoryAssignment assignment = existing.get(0);
        if (!cid.equals(assignment.getCategoryId())) {
            assignment.setCategoryId(cid);
            assignment.setUpdatedById(actor.membershipId());
        }
        return toDto(assignment);
    }

    private CurrentActorContext requireSystemActor() {
        CurrentActorContext actor = catProvider.current();
        if (actor == null
                || actor.membershipDomain() != MembershipDomain.SYSTEM
                || !"SYSTEM".equals(actor.membershipScope())
                || isNullOrBlank(actor.membershipId())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    private CurrentActorContext requireMerchantActor() {
        CurrentActorContext actor = catProvider.current();
        if (actor == null || isNullOrBlank(actor.merchantId()) || isNullOrBlank(actor.membershipId())
                || "STORE".equals(actor.membershipScope())) {
            throw new BusinessException("CATEGORY_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        return actor;
    }

    @Override
    @Transactional
    public ProductCategoryDto upsertMerchantProductCategory(String merchantId,
            String productId, String categoryId, String actorMembershipId) {
        if (isNullOrBlank(merchantId) || isNullOrBlank(productId)
                || isNullOrBlank(categoryId) || isNullOrBlank(actorMembershipId)) {
            throw new BusinessException("BAD_FIELD", HttpStatus.BAD_REQUEST);
        }
        String mid = merchantId.trim();
        String pid = productId.trim();
        String cid = categoryId.trim();
        requireAssignable(mid, pid, cid);
        var existing = repository.findByProductId(pid);
        if (existing.size() > 1) {
            throw new BusinessException(
                    "PRODUCT_CATEGORY_ASSIGNMENT_DUPLICATED", HttpStatus.CONFLICT);
        }
        if (existing.isEmpty()) {
            return toDto(repository.save(ProductCategoryAssignment.builder()
                    .product(pid)
                    .categoryId(cid)
                    .createdById(actorMembershipId.trim())
                    .updatedById(actorMembershipId.trim())
                    .build()));
        }
        ProductCategoryAssignment assignment = existing.get(0);
        if (!cid.equals(assignment.getCategoryId())) {
            assignment.setCategoryId(cid);
            assignment.setUpdatedById(actorMembershipId.trim());
        }
        return toDto(assignment);
    }

    private void requireAssignable(CurrentActorContext actor, String productId, String categoryId) {
        requireAssignable(actor.merchantId(), productId, categoryId);
    }

    private void requireAssignable(String merchantId, String productId, String categoryId) {
        if (!merchantProductQueryApi.existsProduct(merchantId, productId)) {
            throw new BusinessException("PRODUCT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        // Khóa FOR SHARE hàng danh mục + kiểm tra ACTIVE/thuộc Merchant
        // qua contract của Category (Commit 2a: lockActiveCategory đổi
        // từ FOR UPDATE sang FOR SHARE); khóa giữ tới hết transaction
        // nên tắt/thay thế danh mục (FOR UPDATE) không chạy xen giữa
        // kiểm tra và ghi assignment, nhiều request gắn cùng Category
        // SYSTEM không xếp hàng. Thứ tự Category -> Product/assignment:
        // đường sửa assignment chỉ đọc dòng cũ (không khóa) trước điểm
        // này, mutation assignment diễn ra sau khóa Category, khớp
        // replace-and-inactivate (Category FOR UPDATE -> Product tăng
        // dần -> assignment) nên không AB-BA. Tạo Product/adopt
        // template qua AtomicProductCreateApi đã khóa Category trước
        // khi insert Product rồi mới tới đây.
        categoryWriteApi.lockActiveCategory(merchantId, categoryId);
    }

    private boolean isNullOrBlank(String value) {
        return value == null || value.isBlank();
    }

    private ProductCategoryDto toDto(ProductCategoryAssignment entity) {
        return new ProductCategoryDto(
                entity.getProductCategoryAssignmentId(),
                entity.getCategoryId(),
                entity.getProduct(),
                entity.getCreatedById(),
                entity.getUpdatedById(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.atZone(ZoneId.systemDefault()).toInstant();
    }
}
