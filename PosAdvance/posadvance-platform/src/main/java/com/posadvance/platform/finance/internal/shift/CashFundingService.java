package com.posadvance.platform.finance.internal.shift;

import com.posadvance.platform.finance.api.FinancePermissions;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/**
 * Confirmed physical funds only. Proposal is not cash and never increases
 * available funds.
 */
@Service
@RequiredArgsConstructor
public class CashFundingService {
    private final CashShiftStore store;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final MerchantQueryApi merchants;
    private final CashShiftProperties properties;

    CurrentActorContext require(String merchant, String storeId, String resource, String action) {
        try {
            var a = actors.current();
            if (merchant == null || merchant.isBlank() ||
                    storeId == null || storeId.isBlank() ||
                    a == null || a.keycloakUserId() == null ||
                    a.keycloakUserId().isBlank() || a.membershipId() == null
                    || a.membershipId().isBlank() || !Objects.equals(merchant, a.merchantId())
                    || !a.keycloakUserId().equals(SecurityUtils.getCurrentKeycloakUserId())
                    || !merchants.isStoreActive(merchant, storeId)) {
                throw denied();
            }

            var scope = authorization.checkStoreAccess(a.keycloakUserId(), storeId);
            var d = authorization.authorize(action,
                    FinancePermissions.REFUND_DISBURSEMENT.equals(action) ? "SALES_REFUND" : "CASH_SHIFT", resource,
                    merchant, storeId);
            for (var decision : Arrays.asList(scope, d)) {
                if (decision != null && !decision.allowed() && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason()))
                    throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
                if (decision == null || !decision.allowed() || !merchant.equals(decision.merchantId())
                        || !a.membershipId().equals(decision.membershipId()))
                    throw denied();
            }
            if (!properties.isEnabled())
                throw new BusinessException("CASH_SHIFT_NOT_READY", HttpStatus.SERVICE_UNAVAILABLE);
            return a;
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw denied();
        }
    }

    @Transactional
    public CashShiftStore.Funding propose(UUID shiftId, UUID key, String kind, BigDecimal amount, String currency,
            String note) {
        enabled();
        var s = store.get(shiftId).orElseThrow(CashFundingService::denied);
        var a = require(s.merchantId(), s.storeId(), s.id().toString(), "CASH_SHIFT_FUND");
        validate(amount, currency);
        if (key == null || kind == null || !Set.of("OPENING_FLOAT", "CASH_IN").contains(kind) || note == null
                || note.isBlank() || note.length() > 1000)
            throw CashShiftService.bad("INVALID_CASH_FUNDING");
        store.lock(s.merchantId(), s.storeId(), s.cashierId());
        s = store.get(shiftId).orElseThrow(CashFundingService::denied);
        UUID id = UUID.nameUUIDFromBytes((shiftId + ":" + key).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var old = store.funding(id);
        if (old.isPresent()) {
            var f = old.get();
            if (!kind.equals(f.kind()) || amount.compareTo(f.amount()) != 0 || !currency.equals(f.currencyCode())
                    || !note.equals(f.note()) || !a.keycloakUserId().equals(f.giverId())
                    || !a.membershipId().equals(f.giverMembershipId()))
                throw CashShiftService.conflict("FUNDING_KEY_REUSED");
            return f;
        }
        openToday(s);
        if ("OPENING_FLOAT".equals(kind)
                && store.fundingForShift(shiftId).stream().anyMatch(f -> "OPENING_FLOAT".equals(f.kind())))
            throw CashShiftService.conflict("OPENING_FLOAT_ALREADY_PROPOSED");
        var f = new CashShiftStore.Funding(id, shiftId, s.merchantId(), s.storeId(), s.cashierId(), kind, amount,
                currency, a.keycloakUserId(), a.membershipId(), key.toString(), note, Instant.now());
        store.propose(f);
        return f;
    }

    @Transactional
    public CashShiftView confirm(UUID shiftId, UUID fundingId, BigDecimal received) {
        enabled();
        // lay bao cao tu id duoc gui
        var s = store.get(shiftId).orElseThrow(CashFundingService::denied);

        // Check trung khop voi context trung store merchant voi cash shift
        var a = require(s.merchantId(), s.storeId(), s.id().toString(), FinancePermissions.CASH_SHIFT_OPERATION);

        // neu khong phai la cashier thi tu choi
        if (!s.cashierId().equals(a.membershipId())) {
            throw denied();
        }

        // luu cash shift guar
        store.lock(s.merchantId(), s.storeId(), s.cashierId());

        s = store.get(shiftId).orElseThrow(CashFundingService::denied);
        var f = store.funding(fundingId).orElseThrow(CashFundingService::denied);

        if (!s.id().equals(f.shiftId()) || !s.merchantId().equals(f.merchantId()) || !s.storeId().equals(f.storeId())
                || !s.cashierId().equals(f.cashierId())) {
            throw denied();
        }

        validate(received, f.currencyCode());

        if (received.compareTo(f.amount()) != 0) {
            throw CashShiftService.conflict("RECEIVED_CASH_DIFFERS_FROM_HANDOVER");
        }

        var entries = store.cashEntries(shiftId);

        if (entries.stream().anyMatch(e -> e.sourceKey().equals("FUND:" + fundingId))) {
            return s;
        }

        openToday(s);

        var e = new CashLedgerEntry(UUID.randomUUID(), shiftId, f.kind(), received, f.currencyCode(), f.giverId(),
                s.cashierId(), a.membershipId(), Instant.now(), null, "FUND:" + fundingId, f.note());

        store.cashEntry(s, e);
        return refresh(s);
    }

    @Transactional(readOnly = true)
    public List<CashShiftStore.Funding> funding(UUID shiftId) {
        enabled();
        var s = store.get(shiftId).orElseThrow(CashFundingService::denied);
        var a = actors.current();
        require(s.merchantId(), s.storeId(), s.id().toString(),
                a != null && s.cashierId().equals(a.keycloakUserId()) ? FinancePermissions.CASH_SHIFT_OPERATION
                        : "CASH_SHIFT_FUND");
        return store.fundingForShift(shiftId);
    }

    @Transactional
    public CashShiftStore.FloatDefault configure(String storeId, long revision, BigDecimal amount, String currency) {
        var identity = actors.current();
        var a = require(identity == null ? null : identity.merchantId(), storeId, storeId,
                "CASH_SHIFT_FLOAT_CONFIGURE");
        validate(amount, currency);
        store.lockFloatDefaults(a.merchantId(), storeId);
        long current = store.floatDefault(a.merchantId(), storeId).map(CashShiftStore.FloatDefault::revision)
                .orElse(0L);
        if (revision != current)
            throw CashShiftService.conflict("FLOAT_DEFAULT_REVISION_CONFLICT");
        var result = new CashShiftStore.FloatDefault(a.merchantId(), storeId, current + 1, amount, currency,
                a.membershipId(), Instant.now());
        store.floatDefault(result); // append version; never books funds or changes any existing shift
        return result;
    }

    @Transactional(readOnly = true)
    public Optional<CashShiftStore.FloatDefault> configuration(String storeId) {
        var identity = actors.current();
        var a = require(identity == null ? null : identity.merchantId(), storeId, storeId,
                FinancePermissions.CASH_SHIFT_OPERATION);
        return store.floatDefault(a.merchantId(), storeId);
    }

    CashShiftView refresh(CashShiftView s) {
        var now = Instant.now();
        var receipts = store.eligible(s.merchantId(), s.storeId(), s.cashierId(), s.periodStart(),
                now.isBefore(s.periodEnd()) ? now : s.periodEnd());
        var next = CashLedgerMath.snapshot(s, receipts, store.cashEntries(s.id()), s.revision() + 1, true);
        if (!store.update(next, s.revision()))
            throw CashShiftService.conflict("CASH_SHIFT_CONCURRENT_UPDATE");
        return next;
    }

    static void openToday(CashShiftView s) {
        if (!"OPEN".equals(s.status()) || !s.businessDate().equals(LocalDate.now(ZoneId.of(s.zoneId()))))
            throw CashShiftService.conflict("CURRENT_OPEN_CASH_SHIFT_REQUIRED");
    }

    static void validate(BigDecimal amount, String currency) {
        CashShiftService.money(amount);
        if (amount.signum() <= 0 || currency == null || !currency.matches("[A-Z]{3}"))
            throw CashShiftService.bad("INVALID_CASH_AMOUNT_OR_CURRENCY");
        try {
            Currency.getInstance(currency);
        } catch (IllegalArgumentException ex) {
            throw CashShiftService.bad("INVALID_CASH_CURRENCY");
        }
    }

    private void enabled() {
        if (!properties.isEnabled())
            throw new BusinessException("CASH_SHIFT_NOT_READY", HttpStatus.SERVICE_UNAVAILABLE);
    }

    static BusinessException denied() {
        return new BusinessException("CASH_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
