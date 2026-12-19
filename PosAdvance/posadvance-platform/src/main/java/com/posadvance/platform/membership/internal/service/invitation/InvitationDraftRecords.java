package com.posadvance.platform.membership.internal.service.invitation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.dto.invitation.*;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class InvitationDraftRecords {
    record Draft(String id, String merchant, String store, String creator, String status,
            long version, String payload, String sentInvitationId) {
        InvitationDraftResponse response() {
            return new InvitationDraftResponse(id, merchant, store, status, version, sentInvitationId);
        }
    }

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    Draft owned(CurrentActorContext actor, String id, String store, boolean lock) {
        String select = """
                SELECT draft_id, merchant_id, store_id, created_by, status, version, payload, sent_invitation_id
                FROM membership_schema.invitation_draft WHERE draft_id = ?
                """;
        var draft = jdbc.query(select + (lock ? " FOR UPDATE" : ""), (row, index) -> new Draft(
                row.getString(1), row.getString(2), row.getString(3), row.getString(4), row.getString(5),
                row.getLong(6), row.getString(7), row.getString(8)), id).stream().findFirst().orElseThrow(this::denied);
        if (!Objects.equals(draft.merchant(), actor.merchantId()) || !Objects.equals(draft.store(), store)
                || !draft.creator().equals(actor.membershipId())) throw denied();
        return draft;
    }

    Draft save(CurrentActorContext actor, String id, String store, Long version, Object payload) {
        String json = encode(payload);
        if (id == null) {
            id = UUID.randomUUID().toString();
            jdbc.update("""
                    INSERT INTO membership_schema.invitation_draft
                       (draft_id, merchant_id, store_id, created_by, status, version, payload)
                    VALUES (?, ?, ?, ?, 'DRAFT', 0, cast(? as jsonb))
                    """, id, actor.merchantId(), store, actor.membershipId(), json);
        } else {
            requireVersion(owned(actor, id, store, true), version);
            jdbc.update("""
                    UPDATE membership_schema.invitation_draft
                    SET payload = cast(? as jsonb), version = version + 1, updated_at = clock_timestamp()
                    WHERE draft_id = ?
                    """, json, id);
        }
        return owned(actor, id, store, false);
    }

    boolean isSentVersion(Draft draft, Long version) {
        return "SENT".equals(draft.status()) && draft.sentInvitationId() != null
                && version != null && version >= 0 && version == draft.version() - 1;
    }

    void requireVersion(Draft draft, Long version) {
        if (!"DRAFT".equals(draft.status()) || version == null || version != draft.version()) throw conflict();
    }

    void validate(CurrentActorContext actor, String draftId, Long version, String store, Object normalized, boolean lock) {
        if (draftId == null) {
            if (version != null) throw conflict();
            return;
        }
        var draft = owned(actor, draftId, store, lock);
        requireVersion(draft, version);
        try {
            JsonNode stored = mapper.readTree(draft.payload());
            if (!stored.equals(mapper.readTree(encode(normalized)))) {
                // Role và Store là tập hợp, chuẩn hóa sau khi đọc lại DTO.
                Object restored = mapper.treeToValue(stored, normalized.getClass());
                if (!normalized.equals(restored)) throw conflict();
            }
        } catch (JsonProcessingException ex) {
            throw conflict();
        }
    }

    void markSent(String draftId, String invitationId) {
        if (draftId == null) return;
        int updated = jdbc.update("""
                UPDATE membership_schema.invitation_draft
                SET status = 'SENT', sent_invitation_id = ?, version = version + 1, updated_at = clock_timestamp()
                WHERE draft_id = ? AND status = 'DRAFT'
                """, invitationId, draftId);
        if (updated != 1) throw conflict();
    }

    void cancel(CurrentActorContext actor, String draftId, String store, Long version) {
        requireVersion(owned(actor, draftId, store, true), version);
        jdbc.update("""
                UPDATE membership_schema.invitation_draft
                SET status = 'CANCELLED', version = version + 1, updated_at = clock_timestamp()
                WHERE draft_id = ?
                """, draftId);
    }

    String encode(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw conflict();
        }
    }

    <T> T payload(Draft draft, Class<T> type) {
        try {
            return mapper.readValue(draft.payload(), type);
        } catch (JsonProcessingException ex) {
            throw conflict();
        }
    }

    static CreateStaffInvitationRequest content(CreateStaffInvitationRequest request) {
        return reference(request, null, null);
    }

    static CreateStoreInvitationRequest content(CreateStoreInvitationRequest request) {
        return reference(request, null, null);
    }

    static CreateStaffInvitationRequest reference(CreateStaffInvitationRequest request, String id, Long version) {
        return new CreateStaffInvitationRequest(request.firstName(), request.lastName(), request.email(), request.phone(),
                request.roleIds(), request.membershipScope(), request.storeIds(), request.workingStart(),
                request.workingEnd(), request.timeZoneId(), id, version, request.roleId());
    }

    static CreateStoreInvitationRequest reference(CreateStoreInvitationRequest request, String id, Long version) {
        return new CreateStoreInvitationRequest(request.firstName(), request.lastName(), request.email(), request.roleIds(),
                request.workingStart(), request.workingEnd(), request.timeZoneId(), id, version,
                request.roleId(), request.phone());
    }

    private BusinessException denied() {
        return new BusinessException("INVITATION_DRAFT_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }

    BusinessException conflict() {
        return new BusinessException("INVITATION_DRAFT_CHANGED", HttpStatus.CONFLICT);
    }
}
