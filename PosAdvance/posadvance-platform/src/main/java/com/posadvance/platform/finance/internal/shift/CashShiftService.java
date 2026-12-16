package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class CashShiftService {
    private final CashShiftStore store;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;
    private final CashShiftProperties properties;

    public record Capability(boolean enabled, String zoneId, Boolean multipleShiftsPerDay,
            @com.fasterxml.jackson.annotation.JsonFormat(shape = com.fasterxml.jackson.annotation.JsonFormat.Shape.STRING) LocalDate businessDate,
            String boundaryStatus, String warning) {
    }

    public Capability capability(String storeId) {
        var actor = scope(storeId, false);
        var zone = merchants.findStoreTimeZone(actor.merchantId(), storeId);
        boolean ready = properties.isEnabled() && zone.isPresent();
        return new Capability(ready, zone.orElse(null), false, zone.map(z -> LocalDate.now(ZoneId.of(z))).orElse(null),
                ready ? "CONFIGURED" : "MIGRATION_OR_STORE_TIMEZONE_PENDING",
                "Chỉ kiểm tiền bán hàng CASH có cashier attribution; không gán khoản đến muộn vào ca khác, quỹ đầu ca/CASH_IN chỉ được cộng sau xác nhận thực nhận; hoàn tiền chỉ trừ khi có CASH_OUT.");
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<CashShiftView> list(String storeId, boolean manager, int page,
            int size) {
        var a = scope(storeId, manager);
        available();
        if (page < 0 || size < 1 || size > 100)
            throw bad("Invalid page");
        return new org.springframework.data.domain.PageImpl<>(
                store.list(a.merchantId(), storeId, manager ? null : a.keycloakUserId(), page, size),
                org.springframework.data.domain.PageRequest.of(page, size),
                store.count(a.merchantId(), storeId, manager ? null : a.keycloakUserId()));
    }

    @Transactional(readOnly = true)
    public CashShiftView read(UUID id) {
        return authorized(id, false);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<CashShiftStore.PendingReceipt> pending(String storeId, boolean manager,
            int page, int size) {
        var a = scope(storeId, manager);
        available();
        if (page < 0 || size < 1 || size > 100)
            throw bad("Invalid page");
        return store.pending(a.merchantId(), storeId, manager ? null : a.keycloakUserId(), page, size);
    }

    @Transactional(readOnly = true)
    public CashShiftView readForExcel(UUID id) {
        var s = authorized(id, FinancePermissions.FINANCE_EXCEL_RECONCILIATION, false);
        if (!s.cashierId().equals(actors.current().keycloakUserId())
                && !allowed(actors.current(), FinancePermissions.CASH_SHIFT_MANAGEMENT)) throw denied();
        return s;
    }

    @Transactional(readOnly = true)
    public CashShiftView readOwnOpen(UUID id) {
        var s = authorized(id, false);
        if (!s.cashierId().equals(actors.current().keycloakUserId()) || !"OPEN".equals(s.status()))
            throw conflict("Chỉ cashier được nhập ca OPEN của mình");
        return s;
    }

    @Transactional(readOnly = true)
    CashShiftView readOwnOpenForWorkbook(UUID id) {
        var s = readForExcel(id);
        if (!s.cashierId().equals(actors.current().keycloakUserId()) || !"OPEN".equals(s.status()))
            throw conflict("Chỉ cashier được nhập ca OPEN của mình");
        return s;
    }

    @Transactional
    public CashShiftView open(String storeId, LocalDate date, UUID requestId) {
        var a = scope(storeId, false);
        return openCashPeriod(a.merchantId(), storeId, a.keycloakUserId(), date, requestId);
    }

    CashShiftView openCashPeriod(String merchant, String storeId, String cashier, LocalDate date, UUID requestId) {
        available();
        if (date == null || requestId == null)
            throw bad("Ngày và Idempotency-Key bắt buộc");
        ZoneId zone = ZoneId.of(merchants.findStoreTimeZone(merchant, storeId)
                .orElseThrow(() -> conflict("Store chưa cấu hình múi giờ")));
        if (date.isAfter(LocalDate.now(zone)))
            throw bad("Không mở ca tương lai");
        store.lock(merchant, storeId, cashier);
        UUID id = UUID.nameUUIDFromBytes(
                (merchant + ":" + cashier + ":" + requestId).getBytes(StandardCharsets.UTF_8));
        var previous = store.get(id);
        if (previous.isPresent()) {
            var s = previous.get();
            if (!s.storeId().equals(storeId) || !s.businessDate().equals(date))
                throw conflict("Idempotency key đã dùng cho yêu cầu khác");
            return s;
        }
        var day = store.findDate(merchant, storeId, cashier, date);
        if (day.isPresent()) {
            if ("LOCKED".equals(day.get().status()))
                throw conflict("Ca ngày này đã LOCKED, không mở lại");
            return day.get();
        }
        Instant from = date.atStartOfDay(zone).toInstant(), to = date.plusDays(1).atStartOfDay(zone).toInstant(),
                now = Instant.now();
        var rows = store.eligible(merchant, storeId, cashier, from, min(to, now));
        var s = new CashShiftView(id, merchant, storeId, cashier, date, zone.getId(), from, to, "OPEN",
                0, List.copyOf(rows), hash(rows), sum(rows), null, null, null, now, null, null);
        s = CashLedgerMath.snapshot(s, rows, List.of(), 0, true);
        store.insert(s);
        return s;
    }

    @Transactional
    public CashShiftView refresh(UUID id, long version) {
        return refreshPeriod(mutable(id, version));
    }

    CashShiftView refreshPeriod(CashShiftView s) {
        var rows = store.eligible(s.merchantId(), s.storeId(), s.cashierId(), s.periodStart(),
                min(s.periodEnd(), Instant.now()));
        return save(s, CashLedgerMath.snapshot(s, rows, store.cashEntries(s.id()), s.revision()+1, true));
    }

    @Transactional
    public CashShiftView count(UUID id, long version, BigDecimal amount, String reason) {
        return countAuthorized(id, version, amount, reason, FinancePermissions.CASH_SHIFT_RECONCILIATION);
    }

    @Transactional
    CashShiftView countFromWorkbook(UUID id, long version, BigDecimal amount, String reason) {
        return countAuthorized(id, version, amount, reason, FinancePermissions.FINANCE_EXCEL_RECONCILIATION);
    }

    private CashShiftView countAuthorized(UUID id, long version, BigDecimal amount, String reason, String permission) {
        return countPeriod(mutable(id, version, permission), amount, reason);
    }

    CashShiftView countPeriod(CashShiftView s, BigDecimal amount, String reason) {
        money(amount);
        if (reason == null || reason.isBlank() || reason.length() > 1000)
            throw bad("Lý do kiểm đếm bắt buộc");
        return save(s,
                new CashShiftView(s.id(), s.merchantId(), s.storeId(), s.cashierId(), s.businessDate(), s.zoneId(),
                        s.periodStart(), s.periodEnd(), "OPEN", s.revision() + 1, s.transactions(), s.evidenceHash(),
                        s.expected(), amount, amount.subtract(s.expected()), reason, s.openedAt(), null, null, s.cashPosition()));
    }

    @Transactional
    public CashShiftView close(UUID id, long version, UUID requestId, boolean lastCustomerHandled) {
        var original = authorized(id, false);
        var actor = scope(original.storeId(), false);
        if (!original.cashierId().equals(actor.keycloakUserId()))
            throw denied();
        return closeCashPeriod(original, version, requestId, lastCustomerHandled);
    }

    CashShiftView closeCashPeriod(CashShiftView original, long version, UUID requestId, boolean lastCustomerHandled) {
        var id = original.id();
        store.lock(original.merchantId(), original.storeId(), original.cashierId());
        var s = store.get(id).orElseThrow(CashShiftService::denied);
        if ("LOCKED".equals(s.status())) {
            if (requestId != null && requestId.equals(s.closeKey()))
                return s;
            throw conflict("Ca đã LOCKED, không mở lại/chỉnh sửa");
        }
        if (s.revision() != version || requestId == null || !lastCustomerHandled || s.counted() == null)
            throw conflict("Cần phiên bản đúng, kiểm đếm và xác nhận đã xử lý khách cuối");
        Instant cutoff = Instant.now();
        var current = store.eligible(s.merchantId(), s.storeId(), s.cashierId(), s.periodStart(),
                min(s.periodEnd(), cutoff));
        if (store.pendingForPeriod(s.merchantId(), s.storeId(), s.cashierId(), s.periodStart(),
                min(s.periodEnd(), cutoff)))
            throw conflict(
                    "Còn CASH thiếu attribution/currency hoặc chờ đối soát; không được kết luận ca đã đủ chứng cứ");
        if (store.pendingFunding(id)) throw conflict("Còn bàn giao quỹ chưa được xác nhận thực nhận");
        if (!CashLedgerMath.position(s,current,store.cashEntries(id)).evidenceHash().equals(s.evidenceHash()))
            throw conflict("Có giao dịch mới; tải lại dữ liệu và kiểm đếm trước khi khóa");
        store.allocate(s.id(), s.transactions());
        return save(s,
                new CashShiftView(s.id(), s.merchantId(), s.storeId(), s.cashierId(), s.businessDate(), s.zoneId(),
                        s.periodStart(), s.periodEnd(), "LOCKED", s.revision() + 1, s.transactions(), s.evidenceHash(),
                        s.expected(), s.counted(), s.variance(), s.countReason(), s.openedAt(), cutoff, requestId, s.cashPosition()));
    }

    @Transactional(readOnly = true)
    public List<CashShiftView.Review> reviews(UUID id) {
        authorized(id, false);
        return store.reviews(id);
    }

    @Transactional
    public CashShiftView.Review review(UUID id, UUID requestId, String decision, String reason) {
        var s = authorized(id, FinancePermissions.CASH_SHIFT_APPROVAL, false);
        var a = actors.current();
        if (!"LOCKED".equals(s.status()) || requestId == null
                || !Set.of("APPROVE_VARIANCE", "REQUEST_RECONCILIATION").contains(decision) || reason == null
                || reason.isBlank() || reason.length() > 1000)
            throw bad("Cần ca LOCKED và quyết định/lý do hợp lệ");
        UUID decisionId = UUID.nameUUIDFromBytes((id + ":" + requestId).getBytes(StandardCharsets.UTF_8));
        var prior = store.reviews(id).stream().filter(r -> decisionId.equals(r.id())).findFirst();
        if (prior.isPresent()) {
            var p = prior.get();
            if (!p.actorId().equals(a.keycloakUserId()) || !p.decision().equals(decision) || !p.reason().equals(reason))
                throw conflict("Key quyết định đã dùng");
            return p;
        }
        var result = new CashShiftView.Review(decisionId, id, a.keycloakUserId(), decision, reason, s.revision(),
                Instant.now());
        store.review(result, s.merchantId());
        return result;
    }

    private CashShiftView mutable(UUID id, long version) {
        return mutable(id, version, FinancePermissions.CASH_SHIFT_OPERATION);
    }

    private CashShiftView mutable(UUID id, long version, String permission) {
        var s = authorized(id, permission, true);
        var a = actors.current();
        if (!a.keycloakUserId().equals(s.cashierId()))
            throw denied();
        store.lock(s.merchantId(), s.storeId(), s.cashierId());
        s = store.get(id).orElseThrow(CashShiftService::denied);
        if (!"OPEN".equals(s.status()) || s.revision() != version)
            throw conflict("Ca khóa hoặc phiên bản đã thay đổi");
        return s;
    }

    private CashShiftView save(CashShiftView before, CashShiftView after) {
        if (!store.update(after, before.revision()))
            throw conflict("Ca thay đổi đồng thời");
        return after;
    }

    private CashShiftView authorized(UUID id, boolean manager) {
        return authorized(id, manager ? FinancePermissions.CASH_SHIFT_MANAGEMENT : null, false);
    }

    private CashShiftView authorized(UUID id, String permission, boolean ownOnly) {
        var identity = actors.current();
        if (identity == null || identity.merchantId() == null || identity.keycloakUserId() == null
                || identity.membershipId() == null)
            throw denied();
        available();
        var s = store.get(id).orElseThrow(CashShiftService::denied);
        String required = permission != null ? permission
                : s.cashierId().equals(identity.keycloakUserId()) ? FinancePermissions.CASH_SHIFT_OPERATION
                : FinancePermissions.CASH_SHIFT_MANAGEMENT;
        var a = scope(s.storeId(), required);
        if (!s.merchantId().equals(a.merchantId())
                || (ownOnly && !s.cashierId().equals(a.keycloakUserId())))
            throw denied();
        return s;
    }

    private CurrentActorContext scope(String storeId, boolean manager) {
        return scope(storeId, manager ? FinancePermissions.CASH_SHIFT_MANAGEMENT : FinancePermissions.CASH_SHIFT_OPERATION);
    }

    private CurrentActorContext scope(String storeId, String permission) {
        var a = actors.current();
        if (a == null || a.keycloakUserId() == null || a.membershipId() == null || a.merchantId() == null)
            throw denied();
        if (storeId == null || !merchants.isStoreActive(a.merchantId(), storeId))
            throw denied();
        var authDecision = authorization.authorize(permission, "STORE", storeId, a.merchantId(), storeId);
        if (authDecision == null || !authDecision.allowed() || !a.merchantId().equals(authDecision.merchantId())
                || !a.membershipId().equals(authDecision.membershipId())) {
            if (authDecision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(authDecision.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            throw denied();
        }
        var d = authorization.checkStoreAccess(a.keycloakUserId(), storeId);
        if (d == null || !d.allowed() || !a.merchantId().equals(d.merchantId())
                || !a.membershipId().equals(d.membershipId()))
            throw denied();
        return a;
    }

    private boolean allowed(CurrentActorContext a, String permission) {
        var d = authorization.checkPermission(a.merchantId(), a.keycloakUserId(), permission);
        if (d != null && !d.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(d.reason())) {
            throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
        }
        return d != null && d.allowed() && a.merchantId().equals(d.merchantId())
                && a.membershipId().equals(d.membershipId());
    }

    private void available() {
        if (!properties.isEnabled())
            throw new BusinessException("CASH_SHIFT_NOT_READY: cần rollout migration sandbox đã được duyệt",
                    HttpStatus.SERVICE_UNAVAILABLE);
    }

    static void money(BigDecimal v) {
        if (v == null || v.signum() < 0 || v.scale() > 4 || v.precision() > 19 || v.precision() - (long) v.scale() > 15)
            throw bad("Số tiền không hợp lệ");
    }

    static String hash(List<CashShiftView.Receipt> rows) {
        StringBuilder b = new StringBuilder();
        for (var r : rows)
            b.append(r.id()).append('|').append(r.paymentId()).append('|').append(r.orderId()).append('|')
                    .append(r.amount().stripTrailingZeros().toPlainString()).append('|').append(r.occurredAt())
                    .append('|').append(r.currencyCode()).append('\n');
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(b.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static BigDecimal sum(List<CashShiftView.Receipt> rows) {
        if (rows.stream().map(CashShiftView.Receipt::currencyCode).distinct().count() > 1)
            throw conflict("Không cộng nhiều tiền tệ vào một biên bản kiểm đếm");
        return rows.stream().map(CashShiftView.Receipt::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Instant min(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }

    static BusinessException conflict(String m) {
        return new BusinessException(m, HttpStatus.CONFLICT);
    }

    static BusinessException bad(String m) {
        return new BusinessException(m, HttpStatus.BAD_REQUEST);
    }

    private static BusinessException denied() {
        return new BusinessException("Cash shift access denied", HttpStatus.FORBIDDEN);
    }
}
