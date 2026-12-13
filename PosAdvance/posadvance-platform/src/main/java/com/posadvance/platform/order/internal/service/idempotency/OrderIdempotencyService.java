package com.posadvance.platform.order.internal.service.idempotency;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.posadvance.platform.order.internal.dto.request.CreateOrderRequest;
import com.posadvance.platform.order.internal.entity.OrderIdempotencyKey;
import com.posadvance.platform.order.internal.exception.IdempotencyConflictException;
import com.posadvance.platform.order.internal.repository.OrderIdempotencyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderIdempotencyService {

    public enum ClaimStatus {
        CLAIMED,           // Winner thread successfully claimed the key; proceed to business execution
        COMPLETED,         // Key already completed in DB; return cached response
        ORDER_EXISTS       // Order already created in DB during a previous attempt; return or resume existing order
    }

    public record ClaimResult<T>(
            ClaimStatus status,
            OrderIdempotencyKey record,
            T cachedResponse,
            String claimToken
    ) {
        public ClaimResult(ClaimStatus status, OrderIdempotencyKey record, T cachedResponse) {
            this(status, record, cachedResponse, record != null ? record.getClaimToken() : null);
        }
    }

    private final OrderIdempotencyRepository idempotencyRepository;
    private final ObjectMapper objectMapper;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse inspectCheckout(
            String merchantId, CreateOrderRequest request) {
        if (request.getIdempotencyKey() == null || request.getIdempotencyKey().isBlank()) {
            throw new IllegalArgumentException("Idempotency key là bắt buộc để kiểm tra checkout");
        }
        var record = idempotencyRepository.findByMerchantIdAndOperationTypeAndIdempotencyKey(
                merchantId, "CREATE_ORDER", request.getIdempotencyKey().trim());
        if (record.isEmpty()) {
            // Absence alone cannot prove that an in-flight request won't claim the key later.
            return new com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse("UNKNOWN", null, false);
        }
        var attempt = record.get();
        if (!attempt.getRequestHash().equals(computeSha256(request))) {
            throw new IdempotencyConflictException("Nội dung checkout không khớp yêu cầu ban đầu");
        }
        return new com.posadvance.platform.order.internal.dto.response.CheckoutAttemptResponse(
                attempt.getStatus(), attempt.getOrderId(),
                "FAILED".equals(attempt.getStatus()) && attempt.getOrderId() == null);
    }

    private static final ObjectMapper CANONICAL_MAPPER = new ObjectMapper()
            .configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS, true)
            .configure(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, true);

    /**
     * Atomically claims an idempotency key BEFORE any business side effects (pricing, stock deduction, order insert).
     * 1. If key doesn't exist -> Insert IN_PROGRESS record in REQUIRES_NEW transaction. Winner proceeds.
     * 2. If concurrent duplicate insert -> DB UNIQUE constraint rejects loser. Loser waits for winner.
     * 3. If key exists with different payload hash -> Throws 409 Conflict.
     * 4. If key exists with COMPLETED status -> Returns cached response immediately.
     * 5. If key exists with orderId attached -> Returns ORDER_EXISTS to prevent duplicate order creation on retry.
     */
    public <T> ClaimResult<T> claimOrRecover(
            String merchantId,
            String operationType,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType
    ) {
        if (merchantId == null || merchantId.isBlank()) {
            throw new IllegalArgumentException("merchantId is mandatory for idempotency control");
        }
        if (operationType == null || operationType.isBlank()) {
            throw new IllegalArgumentException("operationType is mandatory for idempotency control");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return new ClaimResult<>(ClaimStatus.CLAIMED, null, null);
        }

        String trimmedKey = idempotencyKey.trim();
        String requestHash = computeSha256(requestPayload);

        // 1. Check existing record
        Optional<OrderIdempotencyKey> existingOpt = findCommittedRecord(merchantId, operationType, trimmedKey);
        if (existingOpt.isPresent()) {
            return resolveExistingRecord(existingOpt.get(), merchantId, operationType, trimmedKey, requestHash, responseType);
        }

        // 2. Attempt atomic claim in a new transaction
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        String claimToken = UUID.randomUUID().toString();
        try {
            return txTemplate.execute(status -> {
                OrderIdempotencyKey claim = OrderIdempotencyKey.builder()
                        .merchantId(merchantId)
                        .idempotencyKey(trimmedKey)
                        .operationType(operationType)
                        .requestHash(requestHash)
                        .responseStatus(0)
                        .status("IN_PROGRESS")
                        .claimToken(claimToken)
                        .generation(1L)
                        .build();

                idempotencyRepository.saveAndFlush(claim);
                log.info("Successfully claimed idempotency key: merchant={}, op={}, key={}, claimToken={}",
                        merchantId, operationType, trimmedKey, claimToken);
                return new ClaimResult<>(ClaimStatus.CLAIMED, claim, null, claimToken);
            });
        } catch (DataIntegrityViolationException ex) {
            // Concurrent race: Another thread inserted the key first
            log.warn("Concurrent duplicate insertion for idempotency key '{}'. Resolving winner claim.", trimmedKey);

            OrderIdempotencyKey winner = waitForWinnerRecord(merchantId, operationType, trimmedKey, 40, 75);
            return resolveExistingRecord(winner, merchantId, operationType, trimmedKey, requestHash, responseType);
        }
    }

    private <T> ClaimResult<T> resolveExistingRecord(
            OrderIdempotencyKey existing,
            String merchantId,
            String operationType,
            String idempotencyKey,
            String requestHash,
            Class<T> responseType
    ) {
        // Assert request hash match (Same key with altered payload => 409 Conflict)
        if (!existing.getRequestHash().equals(requestHash)) {
            log.error("Idempotency conflict for key '{}': Hash mismatch (stored={}, received={})",
                    idempotencyKey, existing.getRequestHash(), requestHash);
            throw new IdempotencyConflictException(String.format(
                    "Idempotency key '%s' was already used with a different request payload.",
                    idempotencyKey
            ));
        }

        if ("COMPLETED".equals(existing.getStatus()) && existing.getResponsePayload() != null) {
            log.info("Idempotent replay: Key '{}' matched COMPLETED record. Returning cached response.", idempotencyKey);
            return new ClaimResult<>(ClaimStatus.COMPLETED, existing, deserializePayload(existing.getResponsePayload(), responseType));
        }

        if (existing.getOrderId() != null) {
            log.info("Idempotent recovery: Key '{}' already has orderId={}, returning existing order reference.",
                    idempotencyKey, existing.getOrderId());
            return new ClaimResult<>(ClaimStatus.ORDER_EXISTS, existing, null);
        }

        // If IN_PROGRESS and no orderId yet: Wait for winner thread to finish
        OrderIdempotencyKey waited = waitForWinnerRecord(merchantId, operationType, idempotencyKey, 30, 100);
        if ("COMPLETED".equals(waited.getStatus()) && waited.getResponsePayload() != null) {
            return new ClaimResult<>(ClaimStatus.COMPLETED, waited, deserializePayload(waited.getResponsePayload(), responseType));
        }
        if (waited.getOrderId() != null) {
            return new ClaimResult<>(ClaimStatus.ORDER_EXISTS, waited, null);
        }

        // Crash recovery: If IN_PROGRESS for more than 30s without orderId, permit reclamation
        LocalDateTime lastUpdate = existing.getUpdatedAt() != null ? existing.getUpdatedAt() : existing.getCreatedAt();
        if (lastUpdate != null && Duration.between(lastUpdate, LocalDateTime.now()).getSeconds() > 30) {
            log.warn("Idempotency key '{}' claim expired (>30s) without order creation. Reclaiming with fencing.", idempotencyKey);
            return reclaimExpiredClaim(existing, requestHash, responseType);
        }

        throw new IdempotencyConflictException(
                "Yêu cầu với Idempotency-Key '" + idempotencyKey + "' đang được xử lý bởi một tiến trình khác. Vui lòng chờ."
        );
    }

    public void attachOrderId(String merchantId, String operationType, String idempotencyKey, UUID orderId) {
        attachOrderId(merchantId, operationType, idempotencyKey, orderId, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void attachOrderId(String merchantId, String operationType, String idempotencyKey, UUID orderId, String claimToken) {
        if (merchantId == null || idempotencyKey == null || idempotencyKey.isBlank() || orderId == null) {
            return;
        }
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.execute(status -> {
            int updated = idempotencyRepository.attachOrderIdWithFencing(
                    merchantId, operationType, idempotencyKey.trim(), orderId, claimToken
            );
            if (claimToken != null && updated == 0) {
                log.warn("Fencing check failed on attachOrderId: lease lost for key={}", idempotencyKey);
                throw new IllegalStateException("Quyền xử lý (Idempotency Lease) đã bị thu hồi do quá hạn. Không thể gắn Order ID.");
            }
            log.info("Attached orderId={} to idempotency key={}, rowsAffected={}", orderId, idempotencyKey, updated);
            return null;
        });
    }

    public <T> void completeClaim(String merchantId, String operationType, String idempotencyKey, T response, int status) {
        completeClaim(merchantId, operationType, idempotencyKey, response, status, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public <T> void completeClaim(String merchantId, String operationType, String idempotencyKey, T response, int status, String claimToken) {
        if (merchantId == null || idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String serialized = serializePayload(response);
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.execute(st -> {
            int updated = idempotencyRepository.completeClaimWithFencing(
                    merchantId, operationType, idempotencyKey.trim(), "COMPLETED", serialized, status > 0 ? status : 200, claimToken
            );
            if (claimToken != null && updated == 0) {
                log.warn("Fencing check failed on completeClaim: lease lost for key={}", idempotencyKey);
                throw new IllegalStateException("Quyền xử lý (Idempotency Lease) đã bị thu hồi do quá hạn. Không thể hoàn tất giao dịch.");
            }
            log.info("Marked idempotency key={} as COMPLETED with status={}, rowsAffected={}", idempotencyKey, status, updated);
            return null;
        });
    }

    public void failClaim(String merchantId, String operationType, String idempotencyKey, String errorMessage) {
        failClaim(merchantId, operationType, idempotencyKey, errorMessage, null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failClaim(String merchantId, String operationType, String idempotencyKey, String errorMessage, String claimToken) {
        if (merchantId == null || idempotencyKey == null || idempotencyKey.isBlank()) {
            return;
        }
        String serialized = "{\"error\": \"" + (errorMessage != null ? errorMessage.replace("\"", "'") : "Operation failed") + "\"}";
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.execute(st -> {
            int updated = idempotencyRepository.completeClaimWithFencing(
                    merchantId, operationType, idempotencyKey.trim(), "FAILED", serialized, 500, claimToken
            );
            log.warn("Marked idempotency key={} as FAILED: {}, rowsAffected={}", idempotencyKey, errorMessage, updated);
            return null;
        });
    }

    private <T> ClaimResult<T> reclaimExpiredClaim(OrderIdempotencyKey existing, String requestHash, Class<T> responseType) {
        String newClaimToken = UUID.randomUUID().toString();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx.execute(st -> {
            int rows = idempotencyRepository.atomicReclaimExpiredClaim(
                    existing.getMerchantId(),
                    existing.getOperationType(),
                    existing.getIdempotencyKey(),
                    newClaimToken,
                    LocalDateTime.now().minusSeconds(30)
            );
            if (rows > 0) {
                log.info("Successfully reclaimed expired claim for key={}, newClaimToken={}",
                        existing.getIdempotencyKey(), newClaimToken);
                existing.setStatus("IN_PROGRESS");
                existing.setClaimToken(newClaimToken);
                existing.setGeneration(existing.getGeneration() != null ? existing.getGeneration() + 1 : 2L);
                return new ClaimResult<>(ClaimStatus.CLAIMED, existing, null, newClaimToken);
            }
            log.warn("Reclaim race lost for key={}. Re-reading committed record.", existing.getIdempotencyKey());
            OrderIdempotencyKey latest = findCommittedRecord(
                    existing.getMerchantId(), existing.getOperationType(), existing.getIdempotencyKey()
            ).orElse(existing);
            if ("COMPLETED".equals(latest.getStatus()) && latest.getResponsePayload() != null) {
                return new ClaimResult<>(ClaimStatus.COMPLETED, latest, deserializePayload(latest.getResponsePayload(), responseType), null);
            }
            if (latest.getOrderId() != null) {
                return new ClaimResult<>(ClaimStatus.ORDER_EXISTS, latest, null, null);
            }
            throw new IdempotencyConflictException(
                    "Yêu cầu với Idempotency-Key '" + existing.getIdempotencyKey() + "' đã được một tiến trình khác tiếp quản."
            );
        });
    }

    private OrderIdempotencyKey waitForWinnerRecord(
            String merchantId, String operationType, String idempotencyKey, int maxRetries, long backoffMs
    ) {
        for (int i = 0; i < maxRetries; i++) {
            Optional<OrderIdempotencyKey> opt = findCommittedRecord(merchantId, operationType, idempotencyKey);
            if (opt.isPresent()) {
                OrderIdempotencyKey rec = opt.get();
                if ("COMPLETED".equals(rec.getStatus()) || rec.getOrderId() != null) {
                    return rec;
                }
            }
            try {
                Thread.sleep(backoffMs);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return findCommittedRecord(merchantId, operationType, idempotencyKey)
                .orElseThrow(() -> new IllegalStateException("Failed to recover idempotency record: " + idempotencyKey));
    }

    public Optional<OrderIdempotencyKey> findCommittedRecord(String merchantId, String operationType, String idempotencyKey) {
        TransactionTemplate readTemplate = new TransactionTemplate(transactionManager);
        readTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        readTemplate.setReadOnly(true);
        return readTemplate.execute(status ->
                idempotencyRepository.findByMerchantIdAndOperationTypeAndIdempotencyKey(merchantId, operationType, idempotencyKey)
        );
    }

    public <T> Optional<T> getExistingResponse(
            String merchantId,
            String operationType,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType
    ) {
        if (merchantId == null || idempotencyKey == null || idempotencyKey.isBlank()) {
            return Optional.empty();
        }
        Optional<OrderIdempotencyKey> existing = findCommittedRecord(merchantId, operationType, idempotencyKey.trim());
        if (existing.isPresent() && "COMPLETED".equals(existing.get().getStatus())) {
            String requestHash = computeSha256(requestPayload);
            if (!existing.get().getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(String.format(
                        "Idempotency key '%s' was already used with a different request payload.",
                        idempotencyKey
                ));
            }
            return Optional.of(deserializePayload(existing.get().getResponsePayload(), responseType));
        }
        return Optional.empty();
    }

    public <T> T recordCommitted(
            String merchantId,
            String operationType,
            String idempotencyKey,
            Object requestPayload,
            T response,
            UUID orderId
    ) {
        if (merchantId == null || idempotencyKey == null || idempotencyKey.isBlank()) {
            return response;
        }
        String requestHash = computeSha256(requestPayload);
        String serializedResponse = serializePayload(response);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        txTemplate.execute(status -> {
            Optional<OrderIdempotencyKey> existing = idempotencyRepository.findByMerchantIdAndOperationTypeAndIdempotencyKey(
                    merchantId, operationType, idempotencyKey.trim());
            if (existing.isPresent()) {
                idempotencyRepository.updateStatusAndPayload(
                        merchantId, operationType, idempotencyKey.trim(), "COMPLETED", serializedResponse, 200
                );
                if (orderId != null) {
                    idempotencyRepository.updateOrderId(merchantId, operationType, idempotencyKey.trim(), orderId);
                }
            } else {
                OrderIdempotencyKey keyRecord = OrderIdempotencyKey.builder()
                        .merchantId(merchantId)
                        .idempotencyKey(idempotencyKey.trim())
                        .operationType(operationType)
                        .requestHash(requestHash)
                        .responseStatus(200)
                        .status("COMPLETED")
                        .responsePayload(serializedResponse)
                        .orderId(orderId)
                        .build();
                idempotencyRepository.saveAndFlush(keyRecord);
            }
            return null;
        });

        return response;
    }

    public <T> T executeIdempotent(
            String merchantId,
            String operationType,
            String idempotencyKey,
            Object requestPayload,
            Class<T> responseType,
            Supplier<T> businessOperation
    ) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return businessOperation.get();
        }
        ClaimResult<T> claim = claimOrRecover(merchantId, operationType, idempotencyKey, requestPayload, responseType);
        if (claim.status() == ClaimStatus.COMPLETED && claim.cachedResponse() != null) {
            return claim.cachedResponse();
        }

        try {
            T result = businessOperation.get();
            completeClaim(merchantId, operationType, idempotencyKey, result, 200);
            return result;
        } catch (Exception ex) {
            failClaim(merchantId, operationType, idempotencyKey, ex.getMessage());
            throw ex;
        }
    }

    public String computeSha256(Object payload) {
        if (payload == null) {
            return "empty";
        }
        if (payload instanceof CreateOrderRequest req) {
            java.util.Map<String, Object> canonical = new java.util.LinkedHashMap<>();
            canonical.put("storeId", req.getStoreId());
            canonical.put("customerId", req.getCustomerId());
            canonical.put("paymentMethod", req.getPaymentMethod() != null ? req.getPaymentMethod().toUpperCase().trim() : "CASH");
            boolean executionBinding = req.getTaxCheckout() != null || (req.getItems() != null &&
                    req.getItems().stream().anyMatch(i -> i.getTaxLineId() != null));
            if (executionBinding) {
                // Preserve byte-identical v1 canonical data for legacy keys. Same operation namespace prevents duplicate claims.
                canonical.put("fingerprintSchema", 2);
                canonical.put("taxCheckout", req.getTaxCheckout());
            }
            if (req.getItems() != null) {
                java.util.List<java.util.Map<String, Object>> itemMaps = req.getItems().stream()
                        .map(i -> {
                            java.util.Map<String, Object> im = new java.util.LinkedHashMap<>();
                            im.put("variantId", i.getVariantId());
                            im.put("quantity", i.getQuantity());
                            if (executionBinding) im.put("taxLineId", i.getTaxLineId());
                            return im;
                        })
                        .sorted(java.util.Comparator.<java.util.Map<String,Object>,String>comparing(m -> String.valueOf(m.get("variantId")))
                                .thenComparing(m -> executionBinding ? String.valueOf(m.get("taxLineId")) : ""))
                        .toList();
                canonical.put("items", itemMaps);
            }
            return computeSha256Internal(canonical);
        }
        return computeSha256Internal(payload);
    }

    private String computeSha256Internal(Object obj) {
        try {
            Object normalized;
            if (obj instanceof String str) {
                try {
                    normalized = CANONICAL_MAPPER.readValue(str, Object.class);
                } catch (Exception e) {
                    normalized = str;
                }
            } else {
                normalized = obj;
            }
            String canonicalJson = CANONICAL_MAPPER.writeValueAsString(normalized);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonicalJson.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException | JsonProcessingException e) {
            throw new IllegalStateException("Failed to compute SHA-256 request hash", e);
        }
    }

    private <T> String serializePayload(T object) {
        try {
            return objectMapper.writeValueAsString(object);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize idempotency response payload", e);
        }
    }

    private <T> T deserializePayload(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize cached idempotency payload", e);
        }
    }
}
