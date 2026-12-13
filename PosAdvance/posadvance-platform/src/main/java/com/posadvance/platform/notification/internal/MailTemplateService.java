package com.posadvance.platform.notification.internal;

import com.posadvance.platform.notification.api.*;
import com.posadvance.platform.notification.api.MailContracts.*;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.workspace.WorkspaceAccessApi;
import com.posadvance.platform.merchant.api.merchant.OrganizationBranchApi;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import com.posadvance.platform.common.context.*;
import com.posadvance.platform.common.exception.BusinessException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MailTemplateService implements MailTemplateApi {
    private final MailTemplateRepository templates;
    private final MailVersionRepository versions;
    private final MailAuditRepository audits;
    private final SystemMailLibrary library;
    private final StructuredMailRenderer renderer;
    private final CurrentActorContextProvider actors;
    private final AuthorizationApi authorization;
    private final WorkspaceAccessApi workspace;
    private final OrganizationBranchApi branches;
    private final EntityManager entityManager;

    private CurrentActorContext access(String permission, String store) {
        var actor = actors.current();
        if (actor == null || actor.subject() == null || actor.merchantId() == null
                || actor.membershipId() == null)
            throw denied();
        if (store == null && (actor.nativeStore() || !"MERCHANT".equals(actor.membershipScope())))
            throw denied();
        if (store != null && !workspace.canViewStore(actor, store))
            throw denied();
        var decision = authorization.author(permission, "MAIL_TEMPLATE", null, store, actor.subject());
        if (decision == null || !decision.isAllowed() || !actor.merchantId().equals(decision.merchantId())
                || !actor.membershipId().equals(decision.membershipId()))
            throw denied();
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
                && !org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            workspace.lockWrite(permission, actor.merchantId(), actor.membershipId(), store);
        }
        return actor;
    }

    private MailTemplate owned(String id, String permission, boolean lock) {
        var observed = templates.findById(id).orElseThrow(MailTemplateService::denied);
        String merchant = observed.getMerchantId();
        String store = observed.getStoreId();
        var actor = access(permission, store);
        if (!actor.merchantId().equals(merchant)) throw denied();
        if (!lock) return observed;
        var locked = templates.lockById(id).orElseThrow(MailTemplateService::denied);
        entityManager.refresh(locked, LockModeType.PESSIMISTIC_WRITE);
        if (!merchant.equals(locked.getMerchantId()) || !Objects.equals(store, locked.getStoreId())) throw denied();
        return locked;
    }

    public Set<String> layouts(String store) {
        access(MailPermissions.DIRECTORY, store);
        return SystemMailLibrary.LAYOUTS;
    }

    public List<VersionView> library(String store) {
        access(MailPermissions.DIRECTORY, store);
        return Arrays.stream(TemplateKey.values()).map(
                k -> new VersionView(library.id(k), "SYSTEM", 1, library.config(k), "ACTIVE", "SYSTEM", Instant.EPOCH))
                .toList();
    }

    public List<TemplateView> list(String store) {
        var a = access(MailPermissions.DIRECTORY, store);
        return templates.findByMerchantIdOrderByTemplateKeyAsc(a.merchantId()).stream()
                .filter(t -> Objects.equals(store, t.getStoreId())).map(this::view).toList();
    }

    public List<VersionView> history(String id) {
        owned(id, MailPermissions.DIRECTORY, false);
        return versions.findByTemplateIdOrderBySequenceDesc(id).stream().map(this::view).toList();
    }

    public List<Map<String, Object>> audit(String id) {
        owned(id, MailPermissions.DIRECTORY, false);
        return audits.findByTemplateIdOrderByOccurredAtDesc(id).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("action", a.getAction());
            m.put("actorUserId", a.getActorUserId());
            m.put("actorMembershipId", a.getActorMembershipId());
            m.put("versionId", a.getVersionId());
            m.put("occurredAt", a.getOccurredAt());
            return m;
        }).toList();
    }

    @Transactional
    public TemplateView cloneTemplate(Clone request) {
        var actor = access(MailPermissions.MANAGEMENT, request.storeId());
        locale(request.locale());
        if (request.idempotencyKey() == null || request.idempotencyKey().isBlank()
                || request.idempotencyKey().length() > 120)
            throw SystemMailLibrary.bad("IDEMPOTENCY_KEY_REQUIRED");
        var existing = templates.findByMerchantIdAndCloneKey(actor.merchantId(), request.idempotencyKey());
        if (existing.isPresent()) {
            var t = existing.get();
            if (!Objects.equals(t.getStoreId(), request.storeId()) || t.getTemplateKey() != request.key()
                    || !t.getLocale().equals(request.locale())
                    || !t.getCloneSourceVersionId().equals(request.sourceVersionId()))
                throw conflict("IDEMPOTENCY_CONFLICT");
            return view(t);
        }
        Editor source;
        if (library.id(request.key()).equals(request.sourceVersionId()))
            source = library.config(request.key());
        else {
            var v = versions.findById(request.sourceVersionId()).orElseThrow(MailTemplateService::denied);
            var t = owned(v.getTemplateId(), MailPermissions.DIRECTORY, false);
            if (t.getTemplateKey() != request.key() || !Objects.equals(t.getStoreId(), request.storeId())
                    || !"ACTIVE".equals(v.getStatus()) || t.isRetired())
                throw denied();
            source = v.getConfig();
        }
        var t = new MailTemplate();
        t.setTemplateId(UUID.randomUUID().toString());
        t.setMerchantId(actor.merchantId());
        t.setStoreId(request.storeId());
        t.setTemplateKey(request.key());
        t.setLocale(request.locale());
        t.setCloneKey(request.idempotencyKey());
        t.setCloneSourceVersionId(request.sourceVersionId());
        t.setNextSequence(1);
        templates.saveAndFlush(t);
        draft(t, source, actor);
        return view(t);
    }

    @Transactional
    public VersionView newDraft(String id, NewDraft request) {
        var t = owned(id, MailPermissions.MANAGEMENT, true);
        expected(t, request.expectedVersion());
        if (t.isRetired())
            throw conflict("TEMPLATE_RETIRED");
        library.validateForKey(request.config(), t.getTemplateKey());
        return view(draft(t, request.config(), actors.current()));
    }

    private MailTemplateVersion draft(MailTemplate t, Editor config, CurrentActorContext actor) {
        library.validateForKey(config, t.getTemplateKey());
        var v = new MailTemplateVersion();
        v.setVersionId(UUID.randomUUID().toString());
        v.setTemplateId(t.getTemplateId());
        v.setSequence(t.getNextSequence());
        t.setNextSequence(t.getNextSequence() + 1);
        v.setConfig(config);
        v.setStatus("DRAFT");
        v.setCreatedBy(actor.membershipId());
        v.setCreatedAt(Instant.now());
        versions.save(v);
        templates.saveAndFlush(t);
        audit(t, v.getVersionId(), "CREATE_DRAFT", actor);
        return v;
    }

    @Transactional
    public TemplateView publish(String id, Publish request) {
        var t = owned(id, MailPermissions.PUBLICATION, true);
        expected(t, request.expectedVersion());
        if (t.isRetired())
            throw conflict("TEMPLATE_RETIRED");
        var v = versions.findById(request.draftId())
                .filter(x -> id.equals(x.getTemplateId()) && "DRAFT".equals(x.getStatus()))
                .orElseThrow(() -> conflict("DRAFT_REQUIRED"));
        library.validateForKey(v.getConfig(), t.getTemplateKey());
        var others = templates.findByMerchantIdAndStoreIdAndTemplateKeyAndLocaleAndRetiredFalse(t.getMerchantId(),
                t.getStoreId(), t.getTemplateKey(), t.getLocale());
        if (others.stream().anyMatch(x -> !id.equals(x.getTemplateId()) && x.getActiveVersionId() != null))
            throw conflict("ACTIVE_TEMPLATE_CONFLICT");
        if (t.getActiveVersionId() != null) {
            var old = versions.findById(t.getActiveVersionId()).orElseThrow(() -> conflict("TEMPLATE_CORRUPT"));
            old.setStatus("RETIRED");
            versions.save(old);
        }
        v.setStatus("ACTIVE");
        versions.save(v);
        t.setActiveVersionId(v.getVersionId());
        templates.saveAndFlush(t);
        audit(t, v.getVersionId(), "PUBLISH", actors.current());
        return view(t);
    }

    @Transactional
    public TemplateView retire(String id, Long expected) {
        var t = owned(id, MailPermissions.PUBLICATION, true);
        expected(t, expected);
        if (t.getActiveVersionId() != null) {
            var v = versions.findById(t.getActiveVersionId()).orElseThrow(() -> conflict("TEMPLATE_CORRUPT"));
            v.setStatus("RETIRED");
            versions.save(v);
        }
        t.setRetired(true);
        templates.saveAndFlush(t);
        audit(t, t.getActiveVersionId(), "RETIRE", actors.current());
        return view(t);
    }

    public Rendered preview(String store, Preview request) {
        access(MailPermissions.MANAGEMENT, store);
        return renderer.render(
                request.config(), request.key(), Map.of("firstName", "Người nhận xem trước", "merchantName",
                        "Merchant xem trước", "message", "Nội dung xem trước", "sourceReference", "PREVIEW"),
                "https://preview.invalid/action");
    }

    @Override
    public Pin pin(TemplateKey key, String merchant, String store, String locale) {
        scope(merchant, store);
        locale(locale);
        if (key == null)
            throw SystemMailLibrary.bad("TEMPLATE_KEY_REQUIRED");
        MailTemplateVersion v = store == null ? null : active(merchant, store, key, locale);
        if (v == null)
            v = active(merchant, null, key, locale);
        if (v == null) {
            var c = library.config(key);
            return new Pin(library.id(key), c.layout(), 1);
        }
        library.validateForKey(v.getConfig(), key);
        return new Pin(v.getVersionId(), v.getConfig().layout(), 1);
    }

    private MailTemplateVersion active(String merchant, String store, TemplateKey key, String locale) {
        var found = templates
                .findByMerchantIdAndStoreIdAndTemplateKeyAndLocaleAndRetiredFalse(merchant, store, key, locale).stream()
                .filter(t -> t.getActiveVersionId() != null).toList();
        if (found.size() > 1)
            throw conflict("ACTIVE_TEMPLATE_CONFLICT");
        if (found.isEmpty())
            return null;
        var t = found.getFirst();
        return versions.findById(t.getActiveVersionId())
                .filter(v -> t.getTemplateId().equals(v.getTemplateId()) && "ACTIVE".equals(v.getStatus()))
                .orElseThrow(() -> conflict("TEMPLATE_CORRUPT"));
    }

    @Override
    public Rendered render(Pin pin, TemplateKey key, String merchant, String store, Map<String, String> variables,
            String actionUrl) {
        scope(merchant, store);
        if (pin == null || key == null || pin.layoutVersion() != 1)
            throw conflict("INVALID_TEMPLATE_PIN");
        Editor c;
        if (library.id(key).equals(pin.versionId()))
            c = library.config(key);
        else {
            var v = versions.findById(pin.versionId()).orElseThrow(() -> conflict("PINNED_VERSION_MISSING"));
            var t = templates.findById(v.getTemplateId()).orElseThrow(() -> conflict("TEMPLATE_CORRUPT"));
            if (!merchant.equals(t.getMerchantId()) || t.getTemplateKey() != key
                    || (t.getStoreId() != null && !t.getStoreId().equals(store))
                    || !("ACTIVE".equals(v.getStatus()) || "RETIRED".equals(v.getStatus())))
                throw denied();
            c = v.getConfig();
        }
        if (!Objects.equals(pin.layout(), c.layout()))
            throw conflict("INVALID_TEMPLATE_PIN");
        return renderer.render(c, key, variables, actionUrl);
    }

    private void scope(String merchant, String store) {
        if (merchant == null) throw denied();
        var branch = store == null ? branches.findActiveMerchantBranch(merchant) : branches.findActiveStoreBranch(store);
        if (branch.filter(value -> merchant.equals(value.merchantId())).isEmpty()) throw denied();
    }

    private static void locale(String s) {
        if (!"vi".equals(s))
            throw SystemMailLibrary.bad("UNSUPPORTED_TEMPLATE_LOCALE");
    }

    private void expected(MailTemplate t, Long value) {
        if (value == null || !value.equals(t.getVersion()))
            throw conflict("VERSION_CONFLICT");
    }

    private void audit(MailTemplate t, String version, String action, CurrentActorContext a) {
        var x = new MailTemplateAudit();
        x.setAuditId(UUID.randomUUID().toString());
        x.setMerchantId(t.getMerchantId());
        x.setTemplateId(t.getTemplateId());
        x.setVersionId(version);
        x.setAction(action);
        x.setActorMembershipId(a.membershipId());
        x.setActorUserId(a.subject());
        x.setOccurredAt(Instant.now());
        audits.save(x);
    }

    private TemplateView view(MailTemplate t) {
        return new TemplateView(t.getTemplateId(), t.getMerchantId(), t.getStoreId(), t.getTemplateKey(), t.getLocale(),
                t.getVersion(), t.getActiveVersionId(), t.isRetired());
    }

    private VersionView view(MailTemplateVersion v) {
        return new VersionView(v.getVersionId(), v.getTemplateId(), v.getSequence(), v.getConfig(), v.getStatus(),
                v.getCreatedBy(), v.getCreatedAt());
    }

    private static BusinessException denied() {
        return new BusinessException("MAIL_TEMPLATE_SCOPE_DENIED", HttpStatus.FORBIDDEN);
    }

    private static BusinessException conflict(String code) {
        return new BusinessException(code, HttpStatus.CONFLICT);
    }
}
