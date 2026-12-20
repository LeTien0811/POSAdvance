package com.posadvance.platform.accounting.internal.tax.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.domain.TaxpayerProfileVersion;
import com.posadvance.platform.accounting.internal.tax.repository.TaxDecisionStore;
import com.posadvance.platform.accounting.internal.tax.repository.TaxpayerProfileVersionRepository;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.merchant.api.merchant.MerchantQueryApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * TAX-UNLOCK-1: lưu cấu hình thuế trực tiếp cấp Chuỗi Kinh Doanh.
 * Không gửi/phê duyệt/từ chối, không tự-phê-duyệt ngầm: một sự kiện
 * {@code CONFIGURE} + phiên bản {@code CONFIGURED} + cắt timeline
 * {@code [effectiveFrom, null)} trong cùng transaction dưới khóa guard Chuỗi,
 * dùng lại projection/trigger hiện hữu. Khung transaction/retry/commit-uncertain
 * theo mẫu TaxProfileDecisionService.
 */
@Service
@RequiredArgsConstructor
public class TaxConfigurationService {
    private final TaxProfileAccess access;
    private final TaxpayerProfileVersionRepository versions;
    private final TaxDecisionStore store;
    private final PlatformTransactionManager transactions;
    private final TaxCoordinationProperties limits;
    private final MerchantQueryApi merchants;
    private final ObjectMapper json;

    @org.springframework.beans.factory.annotation.Autowired
    private TaxPeriodSalesReadApi periodSales;

    public record ConfigureResult(TaxConfigurationResponse response, boolean replayed) { }

    /** Cấu hình hiệu lực tại {@code at} (null = now máy chủ); chưa cấu hình vẫn 200 configured:false. */
    public TaxConfigurationResponse current(Instant at) {
        var actor = access.require(TaxPermissions.TAX_PROFILE_VIEW);
        Instant point = at == null ? Instant.now() : at;
        var entries = store.effective(actor.merchantId(), point);
        if (entries.size() > 1)
            throw new TaxResolutionException("TAX_PROFILE_OVERLAP", actor.merchantId(), "Conflicting timeline intervals");
        if (entries.isEmpty()) {
            boolean scheduled = store.timeline(actor.merchantId()).stream()
                    .anyMatch(e -> e.effectiveFrom().isAfter(point));
            return TaxConfigurationResponse.notConfigured(actor.merchantId(),
                    scheduled ? "TAX_CONFIGURATION_NOT_YET_EFFECTIVE" : "PROFILE_MISSING");
        }
        var entry = entries.getFirst();
        var version = versions.findByProfileVersionIdAndMerchantId(entry.profileVersionId(), actor.merchantId())
                .orElseThrow(() -> new TaxResolutionException("TAX_PROFILE_MISSING", actor.merchantId(),
                        "Timeline revision unavailable"));
        var event = store.byEventId(actor.merchantId(), entry.decisionEventId()).map(TaxDecisionStore.StoredDecision::event);
        return response(version, entry.effectiveFrom(), entry.effectiveTo(),
                event.map(TaxDecisionResponse::recordedAt).orElse(version.getCreatedAt()),
                event.map(TaxDecisionResponse::actorUserId).orElse(version.getChangedBy()),
                event.map(TaxDecisionResponse::reason).orElse(version.getChangeReason()),
                point);
    }

    /**
     * Lưu cấu hình từ raw body: idempotency hash là SHA-256 của chính byte
     * payload như nhận được — cùng key khác byte (kể cả khoảng trắng/thứ tự
     * field) là 409 TAX_IDEMPOTENCY_CONFLICT.
     */
    public ConfigureResult configure(byte[] rawBody, UUID key) {
        var request = parse(rawBody);
        validate(request, key);
        limits.validate();
        if (TransactionSynchronizationManager.isActualTransactionActive())
            throw invalid("TAX_OUTER_TRANSACTION", "Configuration operation must own its transaction");
        String hash = digest(rawBody);
        long deadline = System.nanoTime() + limits.getOperationDeadlineMs() * 1000000L;
        var actorRef = new AtomicReference<CurrentActorContext>();
        for (int attempt = 0; ; attempt++) {
            var rolledBack = new AtomicBoolean();
            try {
                return template(deadline, false).execute(status -> {
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override public void afterCompletion(int completion) {
                            rolledBack.set(completion == STATUS_ROLLED_BACK);
                        }
                    });
                    var actor = access.currentForLocalOperation();
                    if (actorRef.get() != null && !actorRef.get().equals(actor))
                        throw invalid("TAX_ACTOR_CHANGED", "Selected actor changed during operation");
                    actorRef.set(actor);
                    store.timeouts(limits, remaining(deadline));
                    long revision = store.lock(actor.merchantId());
                    var authority = access.requireLocal(TaxPermissions.TAX_PROFILE_MANAGEMENT);
                    if (!authority.actor().equals(actor))
                        throw invalid("TAX_ACTOR_CHANGED", "Authority changed during operation");
                    var prior = store.byKey(actor.merchantId(), key);
                    if (prior.isPresent()) return replay(prior.get(), hash, actor.merchantId());

                    Instant recorded = store.now(actor.merchantId());
                    Instant effective = request.effectiveFrom() == null ? recorded : request.effectiveFrom();
                    if (effective.isBefore(recorded))
                        throw invalid("TAX_EFFECTIVE_FROM_IN_PAST",
                                "effectiveFrom must be server now or in the future");

                    var before = store.timeline(actor.merchantId());
                    requireMethodChangeOutsideSoldPeriod(actor.merchantId(),request.calculationMethod(),recorded,effective,before);
                    // Kế thừa từ phiên bản gần nhất trên timeline (kể cả lịch tương lai sắp bị cắt).
                    TaxpayerProfileVersion inherit = before.isEmpty() ? null
                            : versions.findByProfileVersionIdAndMerchantId(
                                    before.getLast().profileVersionId(), actor.merchantId()).orElse(null);
                    var resolved = resolve(request, inherit, actor.merchantId());

                    String eventId = UUID.randomUUID().toString();
                    String versionId = versionId(actor, key);
                    var cut = cutTimeline(before, effective, recorded, eventId, versionId);

                    var version = TaxpayerProfileVersion.builder()
                            .profileVersionId(versionId).versionNumber(versionId)
                            .merchantId(actor.merchantId()).taxpayerId(resolved.taxpayerId())
                            .taxCode(resolved.taxCode()).legalName(resolved.legalName())
                            .taxpayerType(resolved.taxpayerType()).calculationMethod(request.calculationMethod())
                            .directTaxBasis(resolved.directTaxBasis()).vatRegistered(resolved.vatRegistered())
                            .roundingPolicy(resolved.roundingPolicy()).vatPricePolicy(resolved.vatPricePolicy())
                            .effectiveFrom(effective).effectiveTo(null)
                            .approvalStatus(TaxProfileApprovalStatus.CONFIGURED)
                            .supersedesVersionId(cut.cutVersionId())
                            .changedBy(actor.keycloakUserId()).changeReason(resolved.changeReason())
                            .createdAt(recorded).filingPeriod(request.filingPeriod()).build();
                    version.validate();
                    // Flush trước khi ghi sự kiện để FK events -> versions thỏa trong cùng tx.
                    versions.saveAndFlush(version);

                    var authorityEvidence = new LinkedHashMap<String, Object>();
                    authorityEvidence.put("permission", authority.permission());
                    authorityEvidence.put("decisionId", authority.decisionId());
                    authorityEvidence.put("reason", authority.reason());
                    authorityEvidence.put("membershipType", actor.membershipType());
                    authorityEvidence.put("membershipVersion", authority.membershipVersion());
                    authorityEvidence.put("merchantId", actor.merchantId());
                    authorityEvidence.put("ownerSelfConfirmation", false);
                    String contentHash = digest(store.write(List.of(version.response(), version.getVersionNumber(),
                            version.getChangedBy(), version.getChangeReason())));
                    var event = new TaxDecisionResponse(eventId, actor.merchantId(), revision + 1,
                            TaxDecisionAction.CONFIGURE, versionId, cut.cutVersionId(),
                            actor.keycloakUserId(), actor.membershipId(), store.write(authorityEvidence), false,
                            contentHash, resolved.changeReason(), resolved.changeReason(), null,
                            effective, recorded, key.toString(), UUID.randomUUID().toString(),
                            before, cut.after());
                    store.append(event, hash);
                    store.replace(actor.merchantId(), cut.after());
                    store.advance(actor.merchantId(), revision);
                    if (remaining(deadline) <= 0)
                        throw invalid("TAX_DEADLINE_EXCEEDED", "Tax operation deadline exceeded");
                    return new ConfigureResult(response(version, effective, null, recorded,
                            actor.keycloakUserId(), resolved.changeReason(), recorded), false);
                });
            } catch (RuntimeException failure) {
                String state = sqlState(failure);
                if (rolledBack.get() && Set.of("40P01", "40001", "55P03").contains(state)
                        && attempt < limits.getMaxRetries()
                        && remaining(deadline) > limits.getBackoffMaxMs() + limits.getLockTimeoutMs() + 100L) {
                    long pause = ThreadLocalRandom.current().nextLong(
                            limits.getBackoffMinMs(), limits.getBackoffMaxMs() + 1L);
                    try {
                        Thread.sleep(pause);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw invalid("TAX_INTERRUPTED", "Tax operation interrupted");
                    }
                    continue;
                }
                // Commit không chắc chắn: đọc lại bền vững theo idempotency key, không replay mù.
                if (!rolledBack.get() && actorRef.get() != null
                        && (state.startsWith("08") || (state.isBlank() && failure instanceof TransactionSystemException))) {
                    Optional<TaxDecisionStore.StoredDecision> found;
                    try {
                        found = template(deadline, true).execute(status -> {
                            var authority = access.requireLocal(TaxPermissions.TAX_PROFILE_MANAGEMENT);
                            if (!actorRef.get().merchantId().equals(authority.actor().merchantId())
                                    || !actorRef.get().membershipId().equals(authority.actor().membershipId())
                                    || !actorRef.get().keycloakUserId().equals(authority.actor().keycloakUserId()))
                                throw invalid("TAX_ACTOR_CHANGED", "Actor changed during commit resolution");
                            return store.byKey(actorRef.get().merchantId(), key);
                        });
                    } catch (RuntimeException resolutionFailure) {
                        throw new TaxResolutionException("TAX_COMMIT_UNCERTAIN", actorRef.get().merchantId(),
                                "Commit outcome unresolved; inspect durable idempotency before any replay",
                                resolutionFailure);
                    }
                    if (found != null && found.isPresent())
                        return replay(found.get(), hash, actorRef.get().merchantId());
                    throw invalid("TAX_COMMIT_UNCERTAIN",
                            "Commit outcome unresolved; inspect durable idempotency before any replay");
                }
                if (Set.of("40P01", "40001", "55P03").contains(state))
                    throw new TaxResolutionException("TAX_RETRY_EXHAUSTED", null,
                            "Tax database contention exceeded the safe retry budget", failure);
                throw failure;
            }
        }
    }

    private record Resolved(String taxpayerId, String taxCode, String legalName, TaxpayerType taxpayerType,
            DirectTaxBasis directTaxBasis, Boolean vatRegistered, RoundingPolicy roundingPolicy,
            VatPricePolicy vatPricePolicy, String changeReason) { }

    /**
     * Mặc định wizard: kế thừa phiên bản gần nhất; lần đầu legalName mặc định
     * là displayName của Chuỗi (MerchantSummaryDto không có legalName riêng —
     * dùng displayName để wizard lưu được, người dùng sửa lại trên form khi
     * cần tên pháp lý đầy đủ). API cấu hình không nhận taxpayerId/taxCode từ
     * client: phiên bản mới qua POST /configuration luôn có taxCode null
     * (tax_code NULL, V5_160) — không kế thừa ngầm từ phiên bản cũ, không lấy
     * từ tóm tắt Chuỗi — và taxpayerId luôn tự gán merchantId (định danh nội
     * bộ, cột DB NOT NULL). Chỉ thiếu legalName sau mặc định mới 422. Khấu trừ mặc định
     * ENTERPRISE/vatRegistered=true/INCLUSIVE/PER_LINE; trực tiếp thiếu căn cứ
     * 422, không đoán.
     */
    private Resolved resolve(TaxConfigurationRequest r, TaxpayerProfileVersion inherit, String merchantId) {
        boolean credit = r.calculationMethod() == TaxCalculationMethod.CREDIT_METHOD;
        if (credit && r.directTaxBasis() != null)
            throw invalid("TAX_CONFIGURATION_INVALID", "CREDIT_METHOD does not accept directTaxBasis");
        var summary = inherit == null ? merchants.getMerchantSummary(merchantId).orElse(null) : null;

        // Không nhận taxCode từ client và không kế thừa ngầm từ phiên bản cũ
        // hay tóm tắt Chuỗi: phiên bản mới qua API này luôn taxCode null.
        String taxCode = null;
        String legalName = firstNonBlank(r.legalName(),
                inherit == null ? null : inherit.getLegalName(),
                summary == null ? null : summary.displayName());
        if (legalName == null)
            throw invalid("TAX_CONFIGURATION_IDENTITY_REQUIRED",
                    "Merchant legal name is required before tax configuration");
        // taxpayer_id vẫn NOT NULL ở DB: luôn tự gán merchantId làm định danh
        // nội bộ (không nhận từ client, không kế thừa phiên bản cũ, không bịa MST).
        String taxpayerId = merchantId;

        DirectTaxBasis basis = null;
        if (!credit) {
            basis = r.directTaxBasis() != null ? r.directTaxBasis()
                    : inherit != null && inherit.getCalculationMethod() == TaxCalculationMethod.DIRECT_METHOD
                            ? inherit.getDirectTaxBasis() : null;
            if (basis == null)
                throw invalid("TAX_DIRECT_BASIS_REQUIRED", "DIRECT_METHOD requires directTaxBasis");
        }
        TaxpayerType taxpayerType = r.taxpayerType();
        if (taxpayerType == null) {
            if (credit) taxpayerType = TaxpayerType.ENTERPRISE;
            else if (inherit != null) taxpayerType = inherit.getTaxpayerType();
            else throw invalid("TAX_CONFIGURATION_INVALID",
                    "DIRECT_METHOD first configuration requires taxpayerType");
        }
        Boolean vatRegistered = r.vatRegistered() != null ? r.vatRegistered()
                : credit ? Boolean.TRUE
                : inherit != null ? inherit.getVatRegistered() : Boolean.FALSE;
        if (credit && (taxpayerType != TaxpayerType.ENTERPRISE || !Boolean.TRUE.equals(vatRegistered)))
            throw invalid("TAX_CONFIGURATION_INVALID",
                    "CREDIT_METHOD requires ENTERPRISE taxpayer with VAT registration");
        RoundingPolicy rounding = r.roundingPolicy() != null ? r.roundingPolicy()
                : inherit != null ? inherit.getRoundingPolicy() : RoundingPolicy.PER_LINE;
        VatPricePolicy pricePolicy = r.defaultVatPricePolicy() != null ? r.defaultVatPricePolicy()
                : inherit != null ? inherit.getVatPricePolicy() : VatPricePolicy.INCLUSIVE;
        String reason = firstNonBlank(r.changeReason(),
                inherit == null ? "Cấu hình thuế ban đầu" : "Cập nhật cấu hình thuế");
        return new Resolved(taxpayerId, taxCode, legalName, taxpayerType, basis, vatRegistered,
                rounding, pricePolicy, reason);
    }

    private record Cut(List<TaxTimelineEntry> after, String cutVersionId) { }

    /**
     * Cắt entry chứa effective tại effective; entry bắt đầu sau effective
     * (lịch tương lai) là xung đột 409, không cắt/thay thế lịch tương lai.
     * Entry bắt đầu đúng effective khi effective ở tương lai cũng là lịch đã
     * hẹn tại mốc đó nên xung đột; khi effective = recorded thì entry đó
     * đang chứa mốc và bị thay thế.
     */
    static Cut cutTimeline(List<TaxTimelineEntry> before, Instant effective, Instant recorded,
            String eventId, String newVersionId) {
        var after = new ArrayList<TaxTimelineEntry>();
        String cutVersionId = null;
        for (var entry : before) {
            if (entry.effectiveFrom().isAfter(effective)
                    || (entry.effectiveFrom().equals(effective) && effective.isAfter(recorded)))
                throw invalid("TAX_FUTURE_SCHEDULE_CONFLICT",
                        "A future tax configuration is already scheduled; it is not replaced implicitly");
            if (entry.contains(effective)) {
                cutVersionId = entry.profileVersionId();
                if (entry.effectiveFrom().isBefore(effective))
                    after.add(new TaxTimelineEntry(entry.profileVersionId(),
                            entry.effectiveFrom(), effective, eventId));
            } else {
                after.add(entry);
            }
        }
        after.add(new TaxTimelineEntry(newVersionId, effective, null, eventId));
        after.sort(Comparator.comparing(TaxTimelineEntry::effectiveFrom)
                .thenComparing(TaxTimelineEntry::profileVersionId)
                .thenComparing(TaxTimelineEntry::decisionEventId));
        for (int i = 1; i < after.size(); i++)
            if (after.get(i - 1).effectiveTo() == null
                    || after.get(i).effectiveFrom().isBefore(after.get(i - 1).effectiveTo()))
                throw invalid("TAX_PROFILE_OVERLAP", "Conflicting Merchant effective profiles");
        return new Cut(List.copyOf(after), cutVersionId);
    }

    private ConfigureResult replay(TaxDecisionStore.StoredDecision stored, String hash, String merchantId) {
        var event = stored.event();
        if (!hash.equals(stored.requestHash()) || event.action() != TaxDecisionAction.CONFIGURE)
            throw invalid("TAX_IDEMPOTENCY_CONFLICT", "Idempotency key already used for a different payload");
        var version = versions.findByProfileVersionIdAndMerchantId(event.profileVersionId(), merchantId)
                .orElseThrow(() -> invalid("TAX_PROFILE_MISSING", "Configured revision unavailable"));
        var entry = event.afterTimeline().stream()
                .filter(e -> e.profileVersionId().equals(event.profileVersionId())).findFirst();
        return new ConfigureResult(response(version,
                entry.map(TaxTimelineEntry::effectiveFrom).orElse(event.effectiveAt()),
                entry.map(TaxTimelineEntry::effectiveTo).orElse(null),
                event.recordedAt(), event.actorUserId(), event.reason(), event.recordedAt()), true);
    }

    private void requireMethodChangeOutsideSoldPeriod(String merchant,TaxCalculationMethod requested,
            Instant recorded,Instant effective,List<TaxTimelineEntry> entries) {
        var active=entries.stream().filter(e->e.contains(recorded)).findFirst().orElse(null);
        if (active==null) return;
        var current=versions.findByProfileVersionIdAndMerchantId(active.profileVersionId(),merchant)
                .orElseThrow(()->invalid("TAX_PROFILE_MISSING","Current profile evidence missing"));
        if (current.getCalculationMethod()==requested) return;
        var filing=current.getFilingPeriod();
        if (filing==null) throw invalid("TAX_FILING_PERIOD_REQUIRED","Current filing period missing");
        var zone=java.time.ZoneId.of("Asia/Ho_Chi_Minh");
        var today=recorded.atZone(zone).toLocalDate();
        boolean quarterly="QUARTERLY".equals(filing.name());
        var start=quarterly?today.withMonth(((today.getMonthValue()-1)/3)*3+1).withDayOfMonth(1):today.withDayOfMonth(1);
        var end=start.plusMonths(quarterly?3:1).atStartOfDay(zone);
        if (effective.isBefore(end.toInstant()) && periodSales.hasFinalizedSales(merchant,start.atStartOfDay(zone).toInstant(),end.toInstant())) {
            String next=end.toOffsetDateTime().toString();
            throw new BusinessException("Kỳ kê khai hiện tại đã có đơn bán hoàn tất. Chỉ đổi phương pháp từ "+next+".",
                    HttpStatus.CONFLICT,"TAX_METHOD_CHANGE_PERIOD_LOCKED",
                    java.util.Map.of("nextEffectiveFrom",next,"filingPeriod",filing.name()));
        }
    }

    /** posSellingEnabled tính tại mốc tham chiếu (recordedAt khi lưu, at khi đọc current). */
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.posadvance.platform.accounting.internal.tax.repository.TurnoverTaxRuleVersionRepository turnoverRules;

    private TaxConfigurationResponse response(TaxpayerProfileVersion v, Instant from, Instant to,
            Instant recordedAt, String changedBy, String changeReason, Instant reference) {
        boolean direct = v.getCalculationMethod() == TaxCalculationMethod.DIRECT_METHOD;
        boolean effectiveNow = !from.isAfter(reference) && (to == null || reference.isBefore(to));
        boolean allowedBasis=v.getDirectTaxBasis()==DirectTaxBasis.TURNOVER;
        boolean turnoverReady=direct && allowedBasis && effectiveNow && v.getRoundingPolicy()==RoundingPolicy.PER_LINE
                && turnoverRules!=null && turnoverRules.findEffectiveApproved(v.getMerchantId(), v.getProfileVersionId(),
                        "DISTRIBUTION_GOODS", TurnoverTaxComponent.VAT, reference).stream()
                .filter(rule->"VND".equals(rule.getCurrencyCode()) && !rule.getApprovedAt().isAfter(reference)).count()==1;
        boolean enabled = effectiveNow && (!direct || turnoverReady);
        String blocked = enabled ? null
                : !effectiveNow ? "TAX_CONFIGURATION_NOT_YET_EFFECTIVE"
                : !allowedBasis ? "DIRECT_METHOD_NOT_YET_ENABLED" : "TURNOVER_VAT_RULE_REQUIRED";
        return new TaxConfigurationResponse(true, v.getProfileVersionId(), v.getMerchantId(),
                v.getCalculationMethod(), v.getFilingPeriod(), v.getTaxpayerId(), v.getTaxCode(),
                v.getLegalName(), v.getTaxpayerType(), v.getDirectTaxBasis(), v.getVatRegistered(),
                v.getRoundingPolicy(), v.getVatPricePolicy(), from, to, recordedAt, changedBy,
                changeReason, enabled, blocked);
    }

    private TaxConfigurationRequest parse(byte[] rawBody) {
        if (rawBody == null || rawBody.length == 0)
            throw new BusinessException("TAX_CONFIGURATION_INVALID", HttpStatus.BAD_REQUEST);
        try {
            // Field lạ (gồm effectiveTo, taxpayerId, taxCode) bị reject thay vì ignore.
            return json.readerFor(TaxConfigurationRequest.class)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(rawBody);
        } catch (java.io.IOException ex) {
            throw new BusinessException("TAX_CONFIGURATION_INVALID", HttpStatus.BAD_REQUEST);
        }
    }

    private static void validate(TaxConfigurationRequest r, UUID key) {
        if (key == null || r == null || r.calculationMethod() == null || r.filingPeriod() == null
                || tooLong(r.legalName(), 255)
                || tooLong(r.changeReason(), 1000)
                || (r.effectiveFrom() != null && r.effectiveFrom().getNano() % 1000 != 0))
            throw new BusinessException("TAX_CONFIGURATION_INVALID", HttpStatus.BAD_REQUEST);
    }

    private static boolean tooLong(String value, int max) {
        return value != null && value.length() > max;
    }

    private static String firstNonBlank(String... values) {
        for (var value : values)
            if (value != null && !value.isBlank()) return value.trim();
        return null;
    }

    private TransactionTemplate template(long deadline, boolean readOnly) {
        long remaining = remaining(deadline);
        if (remaining <= 0) throw invalid("TAX_DEADLINE_EXCEEDED", "Tax operation deadline exceeded");
        var tx = new TransactionTemplate(transactions);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setReadOnly(readOnly);
        tx.setTimeout((int) Math.max(1, Math.min(limits.getTransactionTimeoutSeconds(), (remaining + 999) / 1000)));
        return tx;
    }

    private static String versionId(CurrentActorContext actor, UUID key) {
        String material = "tax-configuration:" + actor.merchantId().length() + ":" + actor.merchantId()
                + actor.membershipId().length() + ":" + actor.membershipId()
                + actor.keycloakUserId().length() + ":" + actor.keycloakUserId() + key;
        return digest(material.getBytes(StandardCharsets.UTF_8));
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String digest(String value) {
        return digest(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String sqlState(Throwable failure) {
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        for (Throwable t = failure; t != null && seen.add(t); t = t.getCause())
            if (t instanceof SQLException sql && sql.getSQLState() != null) return sql.getSQLState();
        return "";
    }

    private static long remaining(long deadline) {
        return (deadline - System.nanoTime()) / 1000000;
    }

    private static TaxResolutionException invalid(String code, String message) {
        return new TaxResolutionException(code, message);
    }
}
