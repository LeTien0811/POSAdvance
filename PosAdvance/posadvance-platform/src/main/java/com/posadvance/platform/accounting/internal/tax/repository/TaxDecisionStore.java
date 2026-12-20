package com.posadvance.platform.accounting.internal.tax.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.posadvance.platform.accounting.api.tax.*;
import com.posadvance.platform.accounting.internal.tax.service.TaxCoordinationProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Fresh SQL projection reads deliberately avoid JPA first-level-cache staleness after guard acquisition. */
@Repository @RequiredArgsConstructor
public class TaxDecisionStore {
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    public record StoredDecision(TaxDecisionResponse event,String requestHash) { }

    public void timeouts(TaxCoordinationProperties p,long remainingMs) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Tax local transaction required");
        p.validate(); long target=Math.max(1,Math.min(p.getTransactionTimeoutSeconds()*1000L,remainingMs));
        jdbc.queryForObject("select set_config('lock_timeout',?,true)",String.class,Math.min(p.getLockTimeoutMs(),target)+"ms");
        jdbc.queryForObject("select set_config('statement_timeout',?,true)",String.class,target+"ms");
        jdbc.queryForObject("select set_config('idle_in_transaction_session_timeout',?,true)",String.class,target+"ms");
    }
    public long lock(String merchant) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Tax local transaction required");
        jdbc.update("insert into accounting_schema.tax_merchant_guards(merchant_id) values (?) on conflict do nothing",merchant);
        return jdbc.queryForObject("select revision from accounting_schema.tax_merchant_guards where merchant_id=? for update",Long.class,merchant);
    }
    public long revision(String merchant) {
        var found=jdbc.queryForList("select revision from accounting_schema.tax_merchant_guards where merchant_id=?",Long.class,merchant);
        return found.isEmpty()?0:found.getFirst();
    }
    public Instant now(String merchant) {
        return jdbc.queryForObject("select greatest(clock_timestamp(),coalesce((select max(recorded_at)+interval '1 microsecond' from accounting_schema.tax_profile_decision_events where merchant_id=?),clock_timestamp()))",Timestamp.class,merchant).toInstant();
    }
    public List<TaxTimelineEntry> timeline(String merchant) {
        return jdbc.query("select * from accounting_schema.tax_profile_effective_timeline where merchant_id=? order by effective_from,profile_version_id,decision_event_id",
                (rs,n)->new TaxTimelineEntry(rs.getString("profile_version_id"),instant(rs,"effective_from"),instant(rs,"effective_to"),rs.getString("decision_event_id")),merchant);
    }
    public List<TaxTimelineEntry> effective(String merchant,Instant at) {
        return jdbc.query("select * from accounting_schema.tax_profile_effective_timeline where merchant_id=? and effective_from<=? and (effective_to is null or ?<effective_to) order by effective_from",
                (rs,n)->new TaxTimelineEntry(rs.getString("profile_version_id"),instant(rs,"effective_from"),instant(rs,"effective_to"),rs.getString("decision_event_id")),merchant,Timestamp.from(at),Timestamp.from(at));
    }
    public Optional<StoredDecision> byKey(String merchant,UUID key) {
        return jdbc.query("select * from accounting_schema.tax_profile_decision_events where merchant_id=? and idempotency_key=?",this::readEvent,merchant,key.toString()).stream().findFirst();
    }
    public Optional<StoredDecision> latest(String merchant,Instant recordedAsOf) {
        return jdbc.query("select * from accounting_schema.tax_profile_decision_events where merchant_id=? and (?::timestamptz is null or recorded_at<=?) order by revision desc limit 1",
                this::readEvent,merchant,recordedAsOf==null?null:Timestamp.from(recordedAsOf),recordedAsOf==null?null:Timestamp.from(recordedAsOf)).stream().findFirst();
    }
    public Optional<StoredDecision> byEventId(String merchant,String eventId) {
        return jdbc.query("select * from accounting_schema.tax_profile_decision_events where merchant_id=? and event_id=?",this::readEvent,merchant,eventId).stream().findFirst();
    }
    public Optional<TaxDecisionAction> latestAction(String merchant,String version) {
        return jdbc.queryForList("select action from accounting_schema.tax_profile_decision_events where merchant_id=? and (profile_version_id=? or replaces_version_id=?) order by revision desc limit 1",String.class,merchant,version,version)
                .stream().findFirst().map(TaxDecisionAction::valueOf);
    }
    public List<TaxDecisionResponse> history(String merchant,int limit) {
        return jdbc.query("select * from accounting_schema.tax_profile_decision_events where merchant_id=? order by revision desc limit ?",this::readEvent,merchant,limit).stream().map(StoredDecision::event).toList();
    }
    public boolean projectionMatches(String merchant) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select accounting_schema.tax_timeline_json(?)=coalesce((select after_timeline from accounting_schema.tax_profile_decision_events where merchant_id=? order by revision desc limit 1),'[]'::jsonb)",Boolean.class,merchant,merchant));
    }
    public void append(TaxDecisionResponse e,String requestHash) {
        jdbc.update("insert into accounting_schema.tax_profile_decision_events(event_id,merchant_id,revision,action,profile_version_id,replaces_version_id,actor_user_id,actor_membership_id,authorization_evidence,owner_self_approval,content_hash,request_hash,reason,evidence,legal_reference,effective_at,recorded_at,idempotency_key,correlation_id,before_timeline,after_timeline) values (?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb)",
                e.eventId(),e.merchantId(),e.revision(),e.action().name(),e.profileVersionId(),e.replacesVersionId(),e.actorUserId(),e.actorMembershipId(),e.authorizationEvidence(),e.ownerSelfApproval(),e.contentHash(),requestHash,e.reason(),e.evidence(),e.legalReference(),Timestamp.from(e.effectiveAt()),Timestamp.from(e.recordedAt()),e.idempotencyKey(),e.correlationId(),encodeTimeline(e.beforeTimeline()),encodeTimeline(e.afterTimeline()));
    }
    public void replace(String merchant,List<TaxTimelineEntry> entries) {
        jdbc.update("delete from accounting_schema.tax_profile_effective_timeline where merchant_id=?",merchant);
        for (var e:entries) jdbc.update("insert into accounting_schema.tax_profile_effective_timeline(merchant_id,profile_version_id,effective_from,effective_to,decision_event_id) values (?,?,?,?,?)",merchant,e.profileVersionId(),Timestamp.from(e.effectiveFrom()),e.effectiveTo()==null?null:Timestamp.from(e.effectiveTo()),e.decisionEventId());
    }
    public void advance(String merchant,long previous) {
        if (jdbc.update("update accounting_schema.tax_merchant_guards set revision=revision+1 where merchant_id=? and revision=?",merchant,previous)!=1)
            throw new TaxResolutionException("TAX_REVISION_STALE",merchant,"Merchant Tax revision changed");
    }
    public String assertAtCommit(String merchant,String version,long revision,Instant taxPoint,Instant deadline,UUID correlation) {
        String id=UUID.randomUUID().toString();
        jdbc.update("insert into accounting_schema.tax_local_write_assertions(assertion_id,merchant_id,profile_version_id,expected_revision,tax_point_at,transaction_deadline,correlation_id) values (?,?,?,?,?,?,?)",id,merchant,version,revision,Timestamp.from(taxPoint),Timestamp.from(deadline),correlation.toString());return id;
    }
    public String write(Object value) {
        try { return json.writeValueAsString(value); } catch(com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Tax evidence serialization failed",ex); }
    }
    public String encodeTimeline(List<TaxTimelineEntry> entries) {
        var rows=new ArrayList<Map<String,Object>>();
        for(var e:entries) {var row=new LinkedHashMap<String,Object>();row.put("version",e.profileVersionId());row.put("from",micros(e.effectiveFrom()));row.put("to",e.effectiveTo()==null?null:micros(e.effectiveTo()));row.put("decision",e.decisionEventId());rows.add(row);}
        return write(rows);
    }
    public List<TaxTimelineEntry> decodeTimeline(String source) {
        try {
            var rows=json.readValue(source,new TypeReference<List<Map<String,Object>>>(){});
            return rows.stream().map(r->new TaxTimelineEntry((String)r.get("version"),fromMicros(((Number)r.get("from")).longValue()),r.get("to")==null?null:fromMicros(((Number)r.get("to")).longValue()),(String)r.get("decision"))).toList();
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException("Invalid persisted Tax evidence",ex); }
    }
    private StoredDecision readEvent(ResultSet rs,int n) throws SQLException {
        var result=new TaxDecisionResponse(rs.getString("event_id"),rs.getString("merchant_id"),rs.getLong("revision"),TaxDecisionAction.valueOf(rs.getString("action")),rs.getString("profile_version_id"),rs.getString("replaces_version_id"),rs.getString("actor_user_id"),rs.getString("actor_membership_id"),rs.getString("authorization_evidence"),rs.getBoolean("owner_self_approval"),rs.getString("content_hash"),rs.getString("reason"),rs.getString("evidence"),rs.getString("legal_reference"),instant(rs,"effective_at"),instant(rs,"recorded_at"),rs.getString("idempotency_key"),rs.getString("correlation_id"),decodeTimeline(rs.getString("before_timeline")),decodeTimeline(rs.getString("after_timeline")));
        return new StoredDecision(result,rs.getString("request_hash"));
    }
    private static Instant instant(ResultSet rs,String column) throws SQLException {var ts=rs.getTimestamp(column);return ts==null?null:ts.toInstant();}
    public static long micros(Instant at) {return Math.addExact(Math.multiplyExact(at.getEpochSecond(),1000000),at.getNano()/1000);}
    private static Instant fromMicros(long value) {return Instant.ofEpochSecond(Math.floorDiv(value,1000000),Math.floorMod(value,1000000)*1000);}
}
