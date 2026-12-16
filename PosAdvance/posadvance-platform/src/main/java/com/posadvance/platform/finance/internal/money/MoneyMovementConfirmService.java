package com.posadvance.platform.finance.internal.money;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.MoneyMovementApi;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Confirm service DUY NHẤT cho biến động tiền thực tế (DEC-11).
 *
 * <p>Khóa tài khoản trước khi xác nhận và ghi movement, số dư, allocation
 * trong cùng transaction. Khóa nguồn chỉ phân biệt retry của lệnh đã ghi.
 * Giao dịch từ nhiều nguồn cần bằng chứng đối soát độc lập.</p>
 */
@Service
public class MoneyMovementConfirmService implements MoneyMovementApi {

    private final MoneyAccountRepository accounts;
    private final MoneyMovementRepository movements;
    private final ObligationRepository obligations;
    private final SettlementAllocationRepository allocations;
    private final ReconcileItemRepository reconcileItems;

    public MoneyMovementConfirmService(MoneyAccountRepository accounts, MoneyMovementRepository movements,
                                       ObligationRepository obligations, SettlementAllocationRepository allocations,
                                       ReconcileItemRepository reconcileItems) {
        this.accounts = accounts;
        this.movements = movements;
        this.obligations = obligations;
        this.allocations = allocations;
        this.reconcileItems = reconcileItems;
    }

    // --- Helper đặt trên luồng chính theo Coding Standards ---

    private static BusinessException bad(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private void validate(String merchantId, ConfirmCommand cmd) {
        if (merchantId == null || merchantId.isBlank() || cmd == null || cmd.accountId() == null
                || cmd.direction() == null || cmd.sourceType() == null
                || cmd.sourceKey() == null || cmd.sourceKey().isBlank()) {
            throw bad("MONEY_MOVEMENT_COMMAND_INVALID");
        }
        if (cmd.amount() == null || cmd.amount().signum() <= 0) {
            throw bad("MONEY_MOVEMENT_AMOUNT_MUST_BE_POSITIVE");
        }
        BigDecimal amount = cmd.amount().stripTrailingZeros();
        if (amount.scale() > 2 || amount.precision() - amount.scale() > 17) {
            throw bad("MONEY_MOVEMENT_AMOUNT_OUT_OF_RANGE");
        }
        if (cmd.currency() == null || cmd.currency().isBlank()) {
            throw bad("MONEY_MOVEMENT_CURRENCY_REQUIRED");
        }
    }

    private void openReconcile(String merchantId, UUID movementId, String reason, String detail, BigDecimal excess) {
        ReconcileItem item = new ReconcileItem();
        item.setMerchantId(merchantId);
        item.setMovementId(movementId);
        item.setReason(reason);
        item.setDetail(detail);
        item.setStatus("OPEN");
        item.setExcessAmount(excess);
        reconcileItems.save(item);
    }

    /** Bằng chứng nhập tay trên tài khoản nối Casso cần được đối soát trước khi ghi sổ. */
    private ConfirmResult stageManualBankEvidence(String merchantId, ConfirmCommand command) {
        String sourceKey = command.sourceKey();
        String joining = java.util.stream.Stream.of(command.accountId(), command.direction(),
                        command.amount().stripTrailingZeros().toPlainString(), command.currency(),
                        command.reference(), command.obligationId())
                .map(value -> value == null ? "-" : value.toString().length() + ":" + value)
                .collect(java.util.stream.Collectors.joining("|"));
        String payloadHash;
        try {
            payloadHash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(joining.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }

        var existing = reconcileItems.findByMerchantIdAndManualSourceKey(merchantId, sourceKey);
        if (existing.isPresent()) {
            if (!payloadHash.equals(existing.get().getManualPayloadHash())) {
                throw new BusinessException("MANUAL_SOURCE_KEY_CONFLICT", HttpStatus.CONFLICT);
            }
            return new ConfirmResult(null, "RECONCILIATION_REQUIRED", BigDecimal.ZERO, command.amount(), true);
        }
        ReconcileItem item = new ReconcileItem();
        item.setMerchantId(merchantId);
        item.setManualSourceKey(sourceKey);
        item.setManualPayloadHash(payloadHash);
        item.setReason("MANUAL_BANK_EVIDENCE_UNMATCHED");
        item.setStatus("OPEN");
        item.setExcessAmount(command.amount());
        reconcileItems.save(item);
        return new ConfirmResult(null, "RECONCILIATION_REQUIRED", BigDecimal.ZERO, command.amount(), false);
    }

    /** Phân bổ bị chặn bởi phần nghĩa vụ còn lại; phần thừa giữ reconcile. */
    private BigDecimal allocate(String merchantId, MoneyMovement movement, UUID obligationId) {
        if (obligationId == null) {
            return BigDecimal.ZERO;
        }
        Obligation obligation = obligations.findByIdForUpdate(obligationId)
                .filter(o -> merchantId.equals(o.getMerchantId()))
                .orElseThrow(() -> bad("OBLIGATION_NOT_FOUND_IN_SCOPE"));
        if (!movement.getCurrency().equals(obligation.getCurrency())) {
            openReconcile(merchantId, movement.getId(), "CURRENCY_MISMATCH",
                    "Movement currency differs from obligation currency", movement.getAmount());
            return BigDecimal.ZERO;
        }
        var existing = allocations.findByObligationIdAndMovementId(obligationId, movement.getId());
        if (existing.isPresent()) {
            return existing.get().getAmount();
        }
        BigDecimal remaining = obligation.getTotalAmount().subtract(obligation.getSettledAmount());
        BigDecimal allocated = movement.getAmount().min(remaining.max(BigDecimal.ZERO));
        if (allocated.signum() > 0) {
            SettlementAllocation allocation = new SettlementAllocation();
            allocation.setMerchantId(merchantId);
            allocation.setObligationId(obligationId);
            allocation.setMovementId(movement.getId());
            allocation.setAmount(allocated);
            allocations.save(allocation);
            obligation.setSettledAmount(obligation.getSettledAmount().add(allocated));
            obligation.setStatus(obligation.getSettledAmount().compareTo(obligation.getTotalAmount()) >= 0
                    ? "SETTLED" : "PARTIALLY_SETTLED");
            obligations.save(obligation);
        }
        BigDecimal excess = movement.getAmount().subtract(allocated);
        if (excess.signum() > 0) {
            // Overpayment / chuyển khoản thật thứ hai sau khi nghĩa vụ đã đủ:
            // tiền đã vào tài khoản nên movement vẫn ghi, phần thừa chờ đối soát.
            openReconcile(merchantId, movement.getId(), "OVERPAYMENT_OR_SECOND_TRANSFER",
                    "Amount exceeds remaining obligation", excess);
        }
        return allocated;
    }

    // --- Luồng nghiệp vụ chính ---

    @Override
    @Transactional
    public ConfirmResult confirm(String merchantId, String actorMembershipId, ConfirmCommand cmd) {
        validate(merchantId, cmd);
        MoneyAccount account = accounts.findByIdForUpdate(cmd.accountId())
                .filter(a -> merchantId.equals(a.getMerchantId()))
                .orElseThrow(() -> new BusinessException("MONEY_ACCOUNT_NOT_FOUND_IN_SCOPE", HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equals(account.getStatus())) {
            throw bad("MONEY_ACCOUNT_INACTIVE");
        }
        if (!account.getCurrency().equals(cmd.currency())) {
            throw bad("MONEY_ACCOUNT_CURRENCY_MISMATCH");
        }
        if (cmd.sourceType() == SourceType.MANUAL && "CASSO".equals(account.getProvider())) {
            return stageManualBankEvidence(merchantId, cmd);
        }
        // Idempotent: cùng nguồn + cùng khóa = cùng một khoản tiền thực tế.
        var duplicate = movements.findByMerchantIdAndSourceKey(merchantId, cmd.sourceKey());
        if (duplicate.isPresent()) {
            MoneyMovement existing = duplicate.get();
            boolean sameFacts = existing.getAccountId().equals(cmd.accountId())
                    && existing.getAmount().compareTo(cmd.amount()) == 0
                    && existing.getCurrency().equals(cmd.currency())
                    && existing.getDirection().equals(cmd.direction().name())
                    && existing.getSourceType().equals(cmd.sourceType().name())
                    && Objects.equals(existing.getReference(), cmd.reference());
            boolean sameObligation = Objects.equals(existing.getRequestedObligationId(), cmd.obligationId());
            if (!sameFacts || !sameObligation) {
                openReconcile(merchantId, existing.getId(), "SOURCE_KEY_FACT_MISMATCH",
                        "Khóa nguồn đã gắn với dữ kiện hoặc nghĩa vụ khác", cmd.amount());
                return new ConfirmResult(existing.getId(), "RECONCILIATION_REQUIRED",
                        BigDecimal.ZERO, cmd.amount(), true);
            }
            // Retry chỉ đọc allocation đã ghi. Không dùng movement cũ để trả nghĩa vụ mới.
            BigDecimal allocated = cmd.obligationId() == null ? BigDecimal.ZERO
                    : allocations.findByObligationIdAndMovementId(cmd.obligationId(), existing.getId())
                            .map(SettlementAllocation::getAmount).orElse(BigDecimal.ZERO);
            return new ConfirmResult(existing.getId(), existing.getStatus(), allocated,
                    cmd.amount().subtract(allocated).max(BigDecimal.ZERO), true);
        }
        // Tiền mặt vật lý không được âm; tài khoản khác cũng không chi vượt số dư đã xác nhận.
        if (cmd.direction() == Direction.OUT && account.getBalance().compareTo(cmd.amount()) < 0) {
            throw bad("CASH".equals(account.getAccountType())
                    ? "PHYSICAL_CASH_CANNOT_GO_NEGATIVE" : "MONEY_ACCOUNT_INSUFFICIENT_BALANCE");
        }
        MoneyMovement movement = new MoneyMovement();
        movement.setMerchantId(merchantId);
        movement.setRequestedObligationId(cmd.obligationId());
        movement.setAccountId(account.getId());
        movement.setDirection(cmd.direction().name());
        movement.setAmount(cmd.amount());
        movement.setCurrency(cmd.currency());
        movement.setSourceType(cmd.sourceType().name());
        movement.setSourceKey(cmd.sourceKey());
        movement.setReference(cmd.reference());
        movement.setStatus("CONFIRMED");
        movement.setActorMembershipId(actorMembershipId);
        movement.setNote(cmd.note());
        movement.setOccurredAt(Instant.now());
        movements.save(movement);
        account.setBalance(cmd.direction() == Direction.IN
                ? account.getBalance().add(cmd.amount())
                : account.getBalance().subtract(cmd.amount()));
        accounts.save(account);
        BigDecimal allocated = cmd.direction() == Direction.IN
                ? allocate(merchantId, movement, cmd.obligationId()) : BigDecimal.ZERO;
        return new ConfirmResult(movement.getId(), movement.getStatus(), allocated,
                cmd.amount().subtract(allocated).max(BigDecimal.ZERO), false);
    }

    /**
     * Chuyển tiền nội bộ: chân OUT xác nhận ngay, chân IN ở trạng thái
     * PENDING_IN_TRANSIT cho tới khi xác nhận nhận; phí là movement riêng.
     * Hai chân liên kết bằng transferGroupId, mỗi chân idempotent theo khóa.
     */
    @Transactional
    public UUID transfer(String merchantId, String actorMembershipId, UUID fromAccountId, UUID toAccountId,
                         BigDecimal amount, BigDecimal fee, String currency, String idempotencyKey) {
        if (fromAccountId == null || toAccountId == null || fromAccountId.equals(toAccountId)) {
            throw bad("TRANSFER_ACCOUNTS_INVALID");
        }
        UUID groupId = UUID.nameUUIDFromBytes((merchantId + ":" + idempotencyKey).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        confirm(merchantId, actorMembershipId, new ConfirmCommand(fromAccountId, Direction.OUT, amount, currency,
                SourceType.TRANSFER, idempotencyKey + ":out", groupId.toString(), null, "Transfer out"));
        if (fee != null && fee.signum() > 0) {
            confirm(merchantId, actorMembershipId, new ConfirmCommand(fromAccountId, Direction.OUT, fee, currency,
                    SourceType.FEE, idempotencyKey + ":fee", groupId.toString(), null, "Transfer fee"));
        }
        // Chân đến chưa cộng số dư: ghi PENDING qua movement riêng, xác nhận khi nhận tiền.
        MoneyAccount destination = accounts.findByIdForUpdate(toAccountId)
                .filter(a -> merchantId.equals(a.getMerchantId()))
                .orElseThrow(() -> new BusinessException("MONEY_ACCOUNT_NOT_FOUND_IN_SCOPE", HttpStatus.NOT_FOUND));
        if (movements.findByMerchantIdAndSourceKey(merchantId, idempotencyKey + ":in").isEmpty()) {
            MoneyMovement pending = new MoneyMovement();
            pending.setMerchantId(merchantId);
            pending.setAccountId(destination.getId());
            pending.setDirection(Direction.IN.name());
            pending.setAmount(amount);
            pending.setCurrency(currency);
            pending.setSourceType(SourceType.TRANSFER.name());
            pending.setSourceKey(idempotencyKey + ":in");
            pending.setReference(groupId.toString());
            pending.setStatus("PENDING_IN_TRANSIT");
            pending.setTransferGroupId(groupId);
            pending.setActorMembershipId(actorMembershipId);
            pending.setOccurredAt(Instant.now());
            movements.save(pending);
        }
        return groupId;
    }

    /** Xác nhận chân đến của transfer: cộng số dư đúng một lần. */
    @Transactional
    public ConfirmResult confirmTransferReceipt(String merchantId, String actorMembershipId, String idempotencyKey) {
        UUID accountId = movements.findAccountIdByMerchantIdAndSourceKey(merchantId, idempotencyKey + ":in")
                .orElseThrow(() -> new BusinessException("TRANSFER_NOT_FOUND", HttpStatus.NOT_FOUND));
        MoneyAccount account = accounts.findByIdForUpdate(accountId)
                .filter(a -> merchantId.equals(a.getMerchantId()))
                .orElseThrow(() -> new BusinessException("MONEY_ACCOUNT_NOT_FOUND_IN_SCOPE", HttpStatus.NOT_FOUND));
        MoneyMovement pending = movements.findByMerchantIdAndSourceKey(merchantId, idempotencyKey + ":in")
                .orElseThrow(() -> new BusinessException("TRANSFER_NOT_FOUND", HttpStatus.NOT_FOUND));
        if (!SourceType.TRANSFER.name().equals(pending.getSourceType())
                || !Direction.IN.name().equals(pending.getDirection())
                || !accountId.equals(pending.getAccountId())) {
            throw bad("TRANSFER_RECEIPT_SOURCE_CONFLICT");
        }
        if ("CONFIRMED".equals(pending.getStatus())) {
            return new ConfirmResult(pending.getId(), pending.getStatus(), BigDecimal.ZERO, BigDecimal.ZERO, true);
        }
        if (!"PENDING_IN_TRANSIT".equals(pending.getStatus())) {
            throw bad("TRANSFER_RECEIPT_INVALID_STATE");
        }
        pending.setStatus("CONFIRMED");
        movements.save(pending);
        account.setBalance(account.getBalance().add(pending.getAmount()));
        accounts.save(account);
        return new ConfirmResult(pending.getId(), pending.getStatus(), BigDecimal.ZERO, BigDecimal.ZERO, false);
    }

    /** Kết quả tra cứu theo khóa idempotency (BCR-01 Option A). */
    public record Outcome(String status, UUID movementId, String movementStatus, String detail) { }

    /**
     * Tra cứu chứng từ theo idempotencyKey trong đúng Merchant.
     * COMMITTED khi movement đã ghi (cashbook: sourceKey = key; transfer:
     * key:out) hoặc bằng chứng thủ công đang chờ đối soát. Không tìm thấy
     * trả NOT_FOUND_UNKNOWN — vắng mặt KHÔNG chứng minh chưa ghi (lần thử
     * trước có thể chưa tới server hoặc đang xử lý), nên không được suy diễn
     * non-commit; retry nguyên payload với cùng key vẫn an toàn nhờ duplicate.
     */
    @Transactional(readOnly = true)
    public Outcome outcome(String merchantId, String idempotencyKey) {
        if (merchantId == null || merchantId.isBlank() || idempotencyKey == null || idempotencyKey.isBlank()) {
            throw bad("IDEMPOTENCY_KEY_REQUIRED");
        }
        var movement = movements.findByMerchantIdAndSourceKey(merchantId, idempotencyKey)
                .or(() -> movements.findByMerchantIdAndSourceKey(merchantId, idempotencyKey + ":out"));
        if (movement.isPresent()) {
            var m = movement.get();
            return new Outcome("COMMITTED", m.getId(), m.getStatus(), m.getSourceKey());
        }
        if (reconcileItems.findByMerchantIdAndManualSourceKey(merchantId, idempotencyKey).isPresent()) {
            return new Outcome("COMMITTED", null, "RECONCILIATION_REQUIRED", idempotencyKey);
        }
        return new Outcome("NOT_FOUND_UNKNOWN", null, null,
                "Không tìm thấy movement theo khóa; vắng mặt không chứng minh chưa ghi.");
    }
}
