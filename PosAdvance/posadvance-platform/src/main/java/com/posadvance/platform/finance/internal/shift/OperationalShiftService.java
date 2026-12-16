package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.finance.api.shift.OperationalShiftGate;
import com.posadvance.platform.membership.api.MemberContextApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class OperationalShiftService implements OperationalShiftGate {
    private final CurrentActorContextProvider actors;
    private final MemberContextApi members;
    private final OrganizationBranchApi branches;
    private final ScopedPermissionApi permissions;
    private final OperationalShiftStore shifts;
    private final CashShiftService cash;
    private final CashShiftStore cashStore;

    private Clock clock = Clock.systemUTC();

    // Chỉ kích hoạt khi các đường truy cập ngoài AuthorizationApi đã được kiểm chứng.
    @Value("${finance.operational-shift.enforce:false}")
    private boolean enforce;

    @Autowired(required = false)
    void useClock(Clock clock) {
        if (clock != null) {
            this.clock = clock;
        }
    }

    void clock(Clock clock) {
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public record Staff(String membershipId, String membershipDomain, String workingId) {}

    public record ShiftView(UUID id, String storeId, String membershipId, String membershipDomain, String subjectId,
            String status, String effectiveStatus, String openedBy, OffsetDateTime openedAt,
            OffsetDateTime authorizedUntil, String closingBy, OffsetDateTime closingAt,
            String closedBy, OffsetDateTime closedAt, UUID cashShiftId, long version,
            OffsetDateTime serverTime) {}

    public record Status(boolean required, boolean exempt, String status, String effectiveStatus,
            ShiftView shift, OffsetDateTime authorizedUntil, OffsetDateTime serverTime, String reason) {
        Status(boolean required, boolean exempt, String status, ShiftView shift) {
            this(required, exempt, status, status, shift,
                    shift == null ? null : shift.authorizedUntil(),
                    shift == null ? null : shift.serverTime(),
                    null);
        }
    }

    @Override
    public boolean allows(CurrentActorContext actor, String store, boolean exempt) {
        return !enforce || !requiresShift(actor, store) || exempt || open(actor, store, false);
    }

    private boolean requiresShift(CurrentActorContext actor, String store) {
        if (actor == null || "SYSTEM".equals(actor.membershipScope()) || actor.assignmentOwner()) {
            return false;
        }
        // Không suy từ tên role hay Membership Domain: mọi STAFF (kể cả khi chuyển sang Merchant view)
        // đều phải có ca OPEN còn hạn [openedAt, authorizedUntil) hoặc được cấp OPERATIONAL_SHIFT_EXEMPT;
        // actor GROUP chỉ kiểm tra khi chạm Store.
        if ("GROUP".equals(actor.membershipScope())) {
            return hasText(store) || hasText(actor.storeId());
        }
        return true;
    }

    private Instant nowMicros() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private boolean isWithinAuthorizedWindow(OperationalShiftStore.Shift shift, Instant now) {
        if (shift == null || !"OPEN".equals(shift.status())) {
            return false;
        }
        if (shift.openedAt() == null || shift.authorizedUntil() == null) {
            return false;
        }
        Instant opened = shift.openedAt().toInstant();
        Instant until = shift.authorizedUntil().toInstant();
        return !now.isBefore(opened) && now.isBefore(until);
    }

    private String resolveEffectiveStatus(OperationalShiftStore.Shift shift, Instant now) {
        if (shift == null) {
            return "NO_ACTIVE_SHIFT";
        }
        if ("OPEN".equals(shift.status()) && !isWithinAuthorizedWindow(shift, now)) {
            return "EXPIRED";
        }
        return shift.status();
    }

    private ShiftView toView(OperationalShiftStore.Shift shift, Instant now) {
        return new ShiftView(
                shift.id(),
                shift.storeId(),
                shift.membershipId(),
                shift.membershipDomain(),
                shift.subjectId(),
                shift.status(),
                resolveEffectiveStatus(shift, now),
                shift.openedBy(),
                shift.openedAt(),
                shift.authorizedUntil(),
                shift.closingBy(),
                shift.closingAt(),
                shift.closedBy(),
                shift.closedAt(),
                shift.cashShiftId(),
                shift.version(),
                OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
    }

    private boolean open(CurrentActorContext actor, String store, boolean lock) {
        String effectiveStore = hasText(store) ? store : actor.storeId();
        if (actor.membershipDomain() == null || actor.workingId() == null || !hasText(effectiveStore)
                || (actor.storeId() != null && !effectiveStore.equals(actor.storeId()))) {
            return false;
        }
        var row = shifts.current(actor, effectiveStore, lock);
        // Luôn đối chiếu đồng hồ Backend SAU khi giữ row lock PostgreSQL tại transaction fence.
        Instant now = nowMicros();
        return row.filter(s -> isWithinAuthorizedWindow(s, now)).isPresent();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void fence(String merchantId, String storeId) {
        if (!enforce) return;
        var actor = actors.current();
        if (actor == null || !hasText(merchantId) || !hasText(storeId)
                || !merchantMatchesActor(actor, merchantId)
                || (hasText(actor.storeId()) && !storeId.equals(actor.storeId()))
                || members.lockCurrentWorking(actor).isEmpty()) {
            throw denied();
        }
        if (requiresShift(actor, storeId) && !permissions.allowed(actor, EXEMPT)
                && !open(actor, storeId, true)) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        if (!hasText(actor.storeId()) && branches.findActiveStoreBranch(storeId)
                .filter(branch -> "GROUP".equals(actor.membershipScope())
                        ? Objects.equals(actor.groupId(), branch.groupId()) && merchantId.equals(branch.merchantId())
                        : merchantId.equals(branch.merchantId()))
                .isEmpty()) {
            throw denied();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean merchantMatchesActor(CurrentActorContext actor, String merchantId) {
        if (merchantId.equals(actor.merchantId())) {
            return true;
        }
        return "GROUP".equals(actor.membershipScope()) && hasText(actor.groupId())
                && branches.findActiveMerchantBranch(merchantId)
                        .filter(branch -> actor.groupId().equals(branch.groupId()))
                        .isPresent();
    }

    @Transactional(readOnly = true)
    public Status own(String store) {
        var actor = actors.current();
        requireBranch(actor, store);
        if (!store.equals(actor.storeId()) || members.findCurrentWorking(actor).isEmpty()) throw denied();
        boolean exempt = permissions.allowed(actor, EXEMPT);
        Instant now = nowMicros();
        OffsetDateTime serverNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        var row = actor.membershipDomain() == null ? null : shifts.current(actor, store, false).orElse(null);
        ShiftView view = row == null ? null : toView(row, now);
        String effective = view == null ? "NO_ACTIVE_SHIFT" : view.effectiveStatus();
        boolean required = enforce && requiresShift(actor, store);
        String reason = switch (effective) {
            case "NO_ACTIVE_SHIFT" -> required && !exempt ? "SHIFT_NOT_OPEN" : null;
            case "EXPIRED" -> row != null && row.authorizedUntil() == null ? "SHIFT_DEADLINE_MISSING" : "SHIFT_EXPIRED";
            case "CLOSING" -> "SHIFT_CLOSING";
            default -> null;
        };
        return new Status(required, exempt, effective, effective, view,
                view == null ? null : view.authorizedUntil(), serverNow, reason);
    }

    @Transactional(readOnly = true)
    public List<Staff> staff(String store) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        return eligible(manager.merchantId(), store).stream()
                .map(actor -> new Staff(actor.membershipId(), actor.membershipDomain().name(), actor.workingId()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ShiftView> list(String store, int page, boolean backlogOnly) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        Instant now = nowMicros();
        return shifts.list(manager.merchantId(), store, backlogOnly, Math.clamp(page, 0, 10000) * 50)
                .stream().map(row -> toView(row, now)).toList();
    }

    @Transactional
    public ShiftView openShift(String store, String member, String domain, OffsetDateTime authorizedUntil) {
        return openShift(store, member, domain, authorizedUntil, null);
    }

    @Transactional
    public ShiftView openShift(String store, String member, String domain, OffsetDateTime authorizedUntil, String requestId) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        String key = hasText(requestId) ? requestId.trim() : null;
        if (key != null && key.length() > 128) {
            throw bad("OPERATIONAL_SHIFT_INVALID_IDEMPOTENCY_KEY");
        }
        if (authorizedUntil == null) {
            throw bad("OPERATIONAL_SHIFT_DEADLINE_REQUIRED");
        }
        OffsetDateTime normalizedUntil = authorizedUntil.truncatedTo(ChronoUnit.MICROS);
        if (key != null) {
            var previous = shifts.findByOpenRequest(manager.merchantId(), store, key);
            if (previous.isPresent()) {
                var row = previous.get();
                if (Objects.equals(row.membershipId(), member)
                        && Objects.equals(row.membershipDomain(), domain)
                        && row.authorizedUntil() != null
                        && row.authorizedUntil().toInstant().equals(normalizedUntil.toInstant())) {
                    return toView(row, nowMicros());
                }
                throw conflict();
            }
        }
        var target = eligible(manager.merchantId(), store).stream()
                .filter(actor -> actor.membershipId().equals(member) && actor.membershipDomain().name().equals(domain)
                        && !manager.subject().equals(actor.subject()))
                .findFirst().orElseThrow(this::denied);
        target = members.lockWorkflowMember(target);
        Instant now = nowMicros();
        if (!normalizedUntil.toInstant().isAfter(now)) {
            throw bad("OPERATIONAL_SHIFT_INVALID_DEADLINE");
        }
        OffsetDateTime openedAt = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        if (!shifts.open(UUID.randomUUID(), target, manager.subject(), openedAt, normalizedUntil, key)) {
            throw conflict();
        }
        return toView(shifts.current(target, store, false).orElseThrow(this::conflict), now);
    }

    @Transactional
    public ShiftView extendShift(String store, UUID id, long expectedVersion, OffsetDateTime authorizedUntil,
            String reason, String requestId) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        if (authorizedUntil == null) {
            throw bad("OPERATIONAL_SHIFT_DEADLINE_REQUIRED");
        }
        if (!hasText(reason) || reason.trim().length() > 1000) {
            throw bad("OPERATIONAL_SHIFT_EXTENSION_REASON_REQUIRED");
        }
        String key = hasText(requestId) ? requestId.trim() : null;
        if (key != null && key.length() > 128) {
            throw bad("OPERATIONAL_SHIFT_INVALID_IDEMPOTENCY_KEY");
        }
        var shift = shifts.lock(manager.merchantId(), store, id).orElseThrow(this::denied);
        if (manager.subject().equals(shift.subjectId())) {
            throw denied();
        }
        String trimmedReason = reason.trim();
        OffsetDateTime normalizedUntil = authorizedUntil.truncatedTo(ChronoUnit.MICROS);
        if (key != null) {
            var existingAudit = shifts.findExtensionByIdempotencyKey(shift.id(), key);
            if (existingAudit.isPresent()) {
                var audit = existingAudit.get();
                if (audit.newAuthorizedUntil().toInstant().equals(normalizedUntil.toInstant())
                        && trimmedReason.equals(audit.reason())) {
                    return toView(shift, nowMicros());
                }
                throw conflict();
            }
        }
        if (shift.version() != expectedVersion || !"OPEN".equals(shift.status())) {
            throw conflict();
        }
        // Xác minh Membership và WorkingContext nhân viên vẫn còn hiệu lực tại Store khi gia hạn.
        var target = members.findWorkflowMembers(manager.merchantId(), store).stream()
                .filter(actor -> actor.membershipId().equals(shift.membershipId())
                        && actor.membershipDomain() != null
                        && shift.membershipDomain().equals(actor.membershipDomain().name())
                        && (shift.workingId() == null || Objects.equals(shift.workingId(), actor.workingId()))
                        && Objects.equals(shift.subjectId(), actor.subject()))
                .findFirst().orElseThrow(this::denied);
        target = members.lockWorkflowMember(target);
        if (members.findWorkflowWorking(target)
                .filter(work -> "STAFF".equals(work.memberType()) && "WORKING".equals(work.status()))
                .isEmpty()) {
            throw denied();
        }
        Instant now = nowMicros();
        Instant nextDeadline = normalizedUntil.toInstant();
        if (!nextDeadline.isAfter(now)
                || (shift.openedAt() != null && !nextDeadline.isAfter(shift.openedAt().toInstant()))
                || (shift.authorizedUntil() != null && !nextDeadline.isAfter(shift.authorizedUntil().toInstant()))) {
            throw bad("OPERATIONAL_SHIFT_INVALID_DEADLINE");
        }
        if (!shifts.extend(shift.id(), normalizedUntil, expectedVersion)) {
            throw conflict();
        }
        OffsetDateTime extendedAt = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        shifts.insertExtensionAudit(new OperationalShiftStore.ExtensionAudit(
                UUID.randomUUID(),
                shift.id(),
                manager.merchantId(),
                store,
                shift.membershipId(),
                shift.membershipDomain(),
                shift.subjectId(),
                manager.subject(),
                manager.membershipId(),
                shift.authorizedUntil(),
                normalizedUntil,
                trimmedReason,
                shift.version(),
                shift.version() + 1,
                key,
                extendedAt));
        return toView(shifts.lock(manager.merchantId(), store, id).orElseThrow(this::conflict), now);
    }

    @Transactional(readOnly = true)
    public List<OperationalShiftStore.ExtensionAudit> listExtensions(String store, UUID id) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        shifts.find(manager.merchantId(), store, id).orElseThrow(this::denied);
        return shifts.listExtensions(manager.merchantId(), store, id);
    }

    @Transactional
    public ShiftView startClosing(String store, UUID id, long version) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        var shift = requireVersion(manager, store, id, version, "OPEN");
        Instant now = nowMicros();
        shifts.startClosing(shift.id(), manager.subject(), OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        return toView(shifts.lock(manager.merchantId(), store, id).orElseThrow(this::conflict), now);
    }

    @Transactional
    public ShiftView close(String store, UUID id, long version, UUID cashShiftId) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        if (!permissions.allowed(manager, FinancePermissions.CASH_SHIFT_RECONCILIATION)) throw denied();
        var shift = requireVersion(manager, store, id, version, "CLOSING");
        if (!shifts.cashReconciled(manager.merchantId(), shift, cashShiftId)) {
            throw new BusinessException("OPERATIONAL_SHIFT_CASH_RECONCILIATION_REQUIRED", HttpStatus.CONFLICT);
        }
        Instant now = nowMicros();
        shifts.close(shift.id(), manager.subject(), cashShiftId, OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        return toView(shifts.lock(manager.merchantId(), store, id).orElseThrow(this::conflict), now);
    }

    @Transactional
    public CashShiftView reconciliation(String store, UUID id, long version, java.time.LocalDate date) {
        var manager = reconciliationManager(store);
        var shift = requireVersion(manager, store, id, version, "CLOSING");
        var period = cash.openCashPeriod(manager.merchantId(), store, shift.subjectId(), date, shift.id());
        if (!overlaps(shift, period)) throw conflict();
        return "OPEN".equals(period.status()) ? cash.refreshPeriod(period) : period;
    }

    @Transactional
    public CashShiftView countAndLockCash(String store, UUID id, long version, UUID cashShiftId,
            long cashRevision, java.math.BigDecimal counted, String reason, boolean lastCustomerHandled, UUID requestId) {
        var manager = reconciliationManager(store);
        var shift = requireVersion(manager, store, id, version, "CLOSING");
        cashStore.lock(manager.merchantId(), store, shift.subjectId());
        var period = cashStore.get(cashShiftId)
                .filter(row -> row.merchantId().equals(manager.merchantId()) && row.storeId().equals(store)
                        && row.cashierId().equals(shift.subjectId()) && overlaps(shift, row)).orElseThrow(this::denied);
        if ("LOCKED".equals(period.status()) && requestId.equals(period.closeKey())) return period;
        if (!"OPEN".equals(period.status()) || period.revision() != cashRevision) throw conflict();
        var countedPeriod = cash.countPeriod(period, counted, reason);
        return cash.closeCashPeriod(countedPeriod, countedPeriod.revision(), requestId, lastCustomerHandled);
    }

    private boolean overlaps(OperationalShiftStore.Shift shift, CashShiftView period) {
        return period.periodStart().isBefore(shift.closingAt().toInstant())
                && period.periodEnd().isAfter(shift.openedAt().toInstant());
    }

    private CurrentActorContext reconciliationManager(String store) {
        var manager = manager(store, FinancePermissions.CASH_SHIFT_MANAGEMENT);
        if (!permissions.allowed(manager, FinancePermissions.CASH_SHIFT_RECONCILIATION)) throw denied();
        return manager;
    }

    private List<CurrentActorContext> eligible(String merchant, String store) {
        return members.findWorkflowMembers(merchant, store).stream()
                .filter(actor -> Objects.equals(store, actor.storeId()) && actor.membershipDomain() != null
                        && actor.workingId() != null && requiresShift(actor, store))
                .filter(actor -> members.findWorkflowWorking(actor)
                        .filter(work -> "STAFF".equals(work.memberType()) && "WORKING".equals(work.status())).isPresent())
                .toList();
    }

    private OperationalShiftStore.Shift requireVersion(CurrentActorContext manager, String store, UUID id,
            long version, String status) {
        var shift = shifts.lock(manager.merchantId(), store, id).orElseThrow(this::denied);
        if (manager.subject().equals(shift.subjectId())) throw denied();
        if (shift.version() != version || !status.equals(shift.status())) throw conflict();
        return shift;
    }

    private CurrentActorContext manager(String store, String permission) {
        var actor = actors.current();
        requireBranch(actor, store);
        if (!permissions.allowed(actor, permission) || members.findCurrentWorking(actor).isEmpty()) throw denied();
        return actor;
    }

    private void requireBranch(CurrentActorContext actor, String store) {
        if (actor == null || actor.merchantId() == null || store == null
                || (actor.storeId() != null && !store.equals(actor.storeId()))
                || branches.findActiveStoreBranch(store)
                        .filter(branch -> actor.merchantId().equals(branch.merchantId())).isEmpty()) throw denied();
    }

    private BusinessException bad(String code) {
        return new BusinessException(code, HttpStatus.BAD_REQUEST);
    }

    private BusinessException denied() {
        return new BusinessException("OPERATIONAL_SHIFT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    private BusinessException conflict() {
        return new BusinessException("OPERATIONAL_SHIFT_STATE_CONFLICT", HttpStatus.CONFLICT);
    }
}
