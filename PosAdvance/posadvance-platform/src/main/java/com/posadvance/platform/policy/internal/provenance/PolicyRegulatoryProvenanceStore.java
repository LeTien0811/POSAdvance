package com.posadvance.platform.policy.internal.provenance;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.policy.api.dto.RegulatoryProvenanceModels.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Policy-owned JDBC persistence, using the existing local datasource/transaction. No schema bootstrap. */
@Repository
@RequiredArgsConstructor
public class PolicyRegulatoryProvenanceStore {
    private final JdbcTemplate jdbc;
    private static final String FROM = " from policy_schema.regulatory_source_reference s "
            + "join policy_schema.policy_version v on v.version_id=s.policy_version_id "
            + "join policy_schema.policy_definition d on d.policy_id=v.policy_id ";
    private static final String SCOPE = "d.owner_scope='MERCHANT' and d.owner_id=? "
            + "and s.registered_owner_scope=d.owner_scope and s.registered_owner_id=d.owner_id";
    private static final String SELECT = "select s.*, v.policy_id, case when exists (select 1 "
            + "from policy_schema.regulatory_source_reference prior "
            + "join policy_schema.policy_version pv on pv.version_id=prior.policy_version_id "
            + "join policy_schema.policy_definition pd on pd.policy_id=pv.policy_id "
            + "where prior.id=s.supersedes_reference_id and prior.registered_owner_scope=d.owner_scope "
            + "and prior.registered_owner_id=d.owner_id and pd.owner_scope=d.owner_scope and pd.owner_id=d.owner_id) "
            + "then s.supersedes_reference_id else null end as scoped_supersedes";

    public record StoredSource(SourceReference source, String intentHash) { }

    public boolean available() {
        try {
            return Boolean.TRUE.equals(jdbc.queryForObject("select to_regclass('policy_schema.regulatory_source_reference') is not null "
                    + "and to_regclass('policy_schema.regulatory_domain_assertion') is not null", Boolean.class));
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public Optional<SourceReference> get(UUID merchant, UUID policy, UUID version, UUID id) {
        try {
            return jdbc.query(SELECT + FROM + "where " + SCOPE + " and v.policy_id=? and s.policy_version_id=? and s.id=?",
                    row(), merchant, policy, version, id).stream().findFirst();
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public Optional<StoredSource> findReplay(UUID merchant, String key) {
        try {
            return jdbc.query(SELECT + FROM + "where " + SCOPE + " and s.idempotency_key=?",
                    (rs, n) -> new StoredSource(row().mapRow(rs, n), rs.getString("idempotency_intent_hash")), merchant, key).stream().findFirst();
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public void insert(UUID merchant, SourceReference s, String key, String intentHash) {
        try {
            int affected = jdbc.update("insert into policy_schema.regulatory_source_reference "
                    + "(id,policy_version_id,registered_owner_scope,registered_owner_id,domain_owner,document_title,publisher,document_number,"
                    + "source_url,document_ref,retrieved_at,effective_from,effective_to,jurisdiction,verification_status,registered_by,registered_at,"
                    + "policy_revision_at_registration,policy_hash_at_registration,registration_authority_evidence_hash,idempotency_key,idempotency_intent_hash) "
                    + "values (?,?,'MERCHANT',?,?,?,?,?,?,?,?,?,?,?,'UNVERIFIED',?,?,?,?,?,?,?)",
                    s.id(), s.policyVersionId(), merchant, s.domainOwner(), s.documentTitle(), s.publisher(), s.documentNumber(),
                    s.sourceUrl(), s.documentRef(), timestamp(s.retrievedAt()), timestamp(s.effectiveFrom()), timestamp(s.effectiveTo()),
                    s.jurisdiction(), s.registeredBy(), timestamp(s.registeredAt()), s.policyRevisionAtRegistration(),
                    s.policyHashAtRegistration(), s.registrationAuthorityEvidenceHash(), key, intentHash);
            if (affected != 1) throw new IllegalStateException("PROVENANCE_INSERT_NOT_CONFIRMED");
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException("PROVENANCE_INTEGRITY_OR_IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT);
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public List<SourceReference> list(UUID merchant, UUID policy, UUID version, long offset, int size) {
        try {
            return jdbc.query(SELECT + FROM + "where " + SCOPE + " and v.policy_id=? and s.policy_version_id=? "
                    + "order by s.registered_at desc,s.id desc limit ? offset ?", row(), merchant, policy, version, size, offset);
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public SourceCounts counts(UUID merchant, UUID policy, UUID version) {
        try {
            return jdbc.queryForObject("select count(*), count(*) filter (where s.verification_status='UNVERIFIED'), "
                    + "count(*) filter (where s.verification_status='VERIFIED')" + FROM + "where " + SCOPE
                    + " and v.policy_id=? and s.policy_version_id=?", (rs, n) -> new SourceCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)),
                    merchant, policy, version);
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    public List<DomainAssertion> assertions(UUID merchant, String domain, String rule, long offset, int size) {
        try {
            return jdbc.query("select * from policy_schema.regulatory_domain_assertion "
                    + "where owner_scope='MERCHANT' and owner_id=? and domain_owner=? and rule_type_code=? "
                    + "order by created_at desc,id desc limit ? offset ?", (rs, n) -> new DomainAssertion(uuid(rs,"id"), rs.getString("rule_type_code"),
                            rs.getString("domain_owner"), rs.getString("applicability_notes"), rs.getString("source_section"),
                            rs.getString("evidence_status"), rs.getString("approved_interpretation_version"), uuid(rs,"created_by"), instant(rs,"created_at")),
                    merchant, domain, rule, size, offset);
        } catch (DataAccessException ex) { throw unavailable(); }
    }
    public long assertionCount(UUID merchant, String domain, String rule) {
        try {
            return jdbc.queryForObject("select count(*) from policy_schema.regulatory_domain_assertion "
                    + "where owner_scope='MERCHANT' and owner_id=? and domain_owner=? and rule_type_code=?", Long.class, merchant, domain, rule);
        } catch (DataAccessException ex) { throw unavailable(); }
    }

    private RowMapper<SourceReference> row() {
        return (rs, n) -> new SourceReference(uuid(rs,"id"), uuid(rs,"policy_id"), uuid(rs,"policy_version_id"), rs.getString("domain_owner"),
                rs.getString("document_title"), rs.getString("publisher"), rs.getString("document_number"), rs.getString("source_url"), rs.getString("document_ref"),
                instant(rs,"retrieved_at"), instant(rs,"effective_from"), instant(rs,"effective_to"), rs.getString("jurisdiction"), uuid(rs,"verified_by"),
                instant(rs,"verified_at"), VerificationStatus.valueOf(rs.getString("verification_status")), uuid(rs,"scoped_supersedes"),
                uuid(rs,"registered_by"), instant(rs,"registered_at"), rs.getLong("policy_revision_at_registration"),
                rs.getString("policy_hash_at_registration"), rs.getString("registration_authority_evidence_hash"));
    }
    private static UUID uuid(ResultSet rs, String key) throws SQLException { return rs.getObject(key, UUID.class); }
    private static Instant instant(ResultSet rs, String key) throws SQLException { var t = rs.getTimestamp(key); return t == null ? null : t.toInstant(); }
    private static Timestamp timestamp(Instant at) { return at == null ? null : Timestamp.from(at); }
    private BusinessException unavailable() { return new BusinessException("PROVENANCE_STORAGE_NOT_READY", HttpStatus.SERVICE_UNAVAILABLE); }
}
