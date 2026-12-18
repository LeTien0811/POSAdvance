package com.posadvance.platform.membership.internal.service.member;

import com.posadvance.platform.membership.api.dto.MemberSearchRequest;
import com.posadvance.platform.membership.api.dto.MemberWorkHistory;
import com.posadvance.platform.membership.api.dto.WorkTermResponse;
import com.posadvance.platform.membership.api.dto.memberRole.MemberHistoricalRole;
import com.posadvance.platform.membership.internal.accountstatus.AccountStatusGuard;
import com.posadvance.platform.membership.internal.repository.MemberContextRepository;
import com.posadvance.platform.membership.internal.repository.role.MemberRoleRepository;
import com.posadvance.platform.membership.internal.repository.term.WorkTermRepository;
import com.posadvance.platform.membership.internal.repository.working.MemberWorkingContextRepository;
import com.posadvance.platform.membership.internal.service.term.WorkTermDates;
import com.posadvance.platform.membership.api.dto.MembershipDto;
import com.posadvance.platform.membership.api.dto.SystemMemberDirectoryRow;
import com.posadvance.platform.membership.internal.entity.MemberWorkingContext;
import com.posadvance.platform.membership.api.membership.MemberQueryApi;
import com.posadvance.platform.membership.internal.entity.Membership;
import com.posadvance.platform.membership.internal.repository.membership.MembershipRepository;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.security.SecurityUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.http.HttpStatus;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class MemberQueryApiImpl implements MemberQueryApi {
    private final MembershipRepository memberships;
    private final MemberContextRepository contexts;
    private final MemberRoleRepository memberRoles;
    private final WorkTermRepository workTerms;
    private final EntityManager entityManager;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final MemberWorkingContextRepository workings;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public MembershipDto lockAuthenticatedMember() {
        SecurityUtils.requireVerifiedEmail();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        Membership member = memberships.findLockedBySubject(subject)
                .orElseThrow(() -> new BusinessException("MEMBER_NOT_FOUND", HttpStatus.FORBIDDEN));
        entityManager.refresh(member, LockModeType.PESSIMISTIC_WRITE);
        AccountStatusGuard.requireNotLockedOrSuspended(member);
        if (!"ACTIVE".equals(member.status())) {
            throw new BusinessException("MEMBER_INACTIVE", HttpStatus.FORBIDDEN);
        }
        return member.facts();
    }

    @Override
    public Optional<MembershipDto> findById(String membershipId) {
        if (membershipId == null || membershipId.isBlank()) {
            return Optional.empty();
        }
        return memberships.findById(membershipId).map(Membership::facts);
    }

    @Override
    public Optional<MembershipDto> findBySubject(String subject) {
        if (subject == null || subject.isBlank()) {
            return Optional.empty();
        }
        return memberships.findBySubject(subject).map(Membership::facts);
    }

    @Override
    public boolean matchesCurrentIdentity(String membershipId, String subject) {
        if (membershipId == null || membershipId.isBlank() || subject == null || subject.isBlank()) {
            return false;
        }
        return memberships.findBySubject(subject)
                .filter(member -> membershipId.equals(member.membershipId()))
                .isPresent();
    }

    private String authenticatedMemberId() {
        SecurityUtils.requireVerifiedEmail();
        String subject = SecurityUtils.requireAuthenticatedJwt().getSubject();
        if (subject == null || subject.isBlank()) {
            throw new BusinessException("MEMBER_IDENTITY_REQUIRED", HttpStatus.UNAUTHORIZED);
        }
        return memberships.findBySubject(subject)
                .orElseThrow(() -> new BusinessException("MEMBER_NOT_FOUND", HttpStatus.NOT_FOUND))
                .membershipId();
    }

    @Override
    public Page<MemberWorkHistory> ownMerchantWorkHistory(Pageable pageable) {
        return ownWorkHistory("MERCHANT", pageable);
    }

    @Override
    public Page<MemberWorkHistory> ownStoreWorkHistory(Pageable pageable) {
        return ownWorkHistory("STORE", pageable);
    }

    private static final String LEGACY_MERCHANT_HISTORY = """
            SELECT legacy.member_merchant_assignment_id, legacy.merchant_id, NULL, legacy.membership_type,
                legacy.working_scope, legacy.working_status, legacy.first_activated_at, legacy.ended_at, legacy.created_at
            FROM membership_schema.member_merchant_assignment legacy
            WHERE legacy.member_id = ? AND NOT EXISTS (
                SELECT 1 FROM membership_schema.member_working_context work
                WHERE work.member_id = legacy.member_id
                  AND ((work.working_scope = 'MERCHANT' AND work.working_id = legacy.member_merchant_assignment_id)
                    OR (work.working_scope = 'STORE' AND work.legacy_merchant_assignment_id = legacy.member_merchant_assignment_id)))
            """;
    private static final String LEGACY_STORE_HISTORY = """
            SELECT legacy.assignment_id, NULL, legacy.store_id, legacy.membership_type,
                'STORE', legacy.working_status, legacy.first_activated_at, legacy.ended_at, legacy.assigned_at
            FROM membership_schema.store_membership_assignment legacy
            WHERE legacy.membership_id = ? AND NOT EXISTS (
                SELECT 1 FROM membership_schema.member_working_context work
                WHERE work.member_id = legacy.membership_id AND work.working_scope = 'STORE'
                  AND work.working_id = legacy.assignment_id)
            """;

    private Page<MemberWorkHistory> ownWorkHistory(String scope, Pageable pageable) {
        String member = authenticatedMemberId();
        String source = """
                SELECT work.working_id AS id,
                    CASE WHEN work.working_scope = 'MERCHANT' THEN work.working_space_id ELSE NULL END AS merchant_id,
                    CASE WHEN work.working_scope = 'STORE' THEN work.working_space_id ELSE NULL END AS store_id,
                    work.working_scope || '_' || work.member_type AS membership_type,
                    work.working_scope, work.working_status,
                    COALESCE(merchant.first_activated_at, store.first_activated_at, history.started) AS started_at,
                    COALESCE(history.ended, merchant.ended_at, store.ended_at) AS ended_at, work.created_at AS sort_at
                FROM membership_schema.member_working_context work
                LEFT JOIN membership_schema.member_merchant_assignment merchant
                  ON work.working_scope = 'MERCHANT' AND merchant.member_id = work.member_id
                  AND merchant.member_merchant_assignment_id = work.working_id
                LEFT JOIN membership_schema.store_membership_assignment store
                  ON work.working_scope = 'STORE' AND store.membership_id = work.member_id
                  AND store.assignment_id = work.working_id
                LEFT JOIN LATERAL (
                    SELECT MIN(changed_at) FILTER (WHERE after_snapshot -> 'working' ->> 'status' = 'WORKING') AS started,
                           MIN(changed_at) FILTER (WHERE after_snapshot -> 'working' ->> 'status' = 'INACTIVE') AS ended
                    FROM membership_schema.member_working_history WHERE working_id = work.working_id
                ) history ON true
                WHERE work.member_id = ? AND work.working_scope = ?
                UNION ALL
                """
                + ("MERCHANT".equals(scope) ? LEGACY_MERCHANT_HISTORY : LEGACY_STORE_HISTORY);
        var size = jdbc.queryForObject("SELECT count(*) FROM (" + source + ") history", Long.class, member, scope,
                member);
        var entries = jdbc.query(source + " ORDER BY sort_at DESC, id DESC LIMIT ? OFFSET ?", (rs, index) -> {
            var start = rs.getTimestamp("started_at");
            var end = rs.getTimestamp("ended_at");
            return new MemberWorkHistory(rs.getString("id"), scope, rs.getString("merchant_id"),
                    rs.getString("store_id"),
                    rs.getString("membership_type"), rs.getString("working_scope"), rs.getString("working_status"),
                    start == null ? null : start.toInstant(), end == null ? null : end.toInstant());
        }, member, scope, member, pageable.getPageSize(), pageable.getOffset());
        return new org.springframework.data.domain.PageImpl<>(entries, pageable, size == null ? 0 : size);
    }

    private Optional<com.posadvance.platform.membership.internal.entity.MemberWorkingContext> ownCanonicalWork(
            String scope, String id, String memberId) {
        if (id == null || scope == null)
            return Optional.empty();
        return workings.findByWorkingId(id).filter(work -> memberId.equals(work.getMemberId())
                && scope.equals(work.getWorkingScope()));
    }

    private void requireOwnAssignment(String domain, String assignmentId, String memberId) {
        if (assignmentId == null || assignmentId.isBlank()
                || (!"MERCHANT".equals(domain) && !"STORE".equals(domain))) {
            throw new BusinessException("WORK_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND);
        }
        boolean owned;
        if ("MERCHANT".equals(domain)) {
            owned = contexts.ownsMerchantAssignment(memberId, assignmentId);
        } else {
            owned = contexts.ownsStoreAssignment(memberId, assignmentId);
        }
        if (!owned)
            throw new BusinessException("WORK_ASSIGNMENT_NOT_FOUND", HttpStatus.NOT_FOUND);
    }

    @Override
    public List<MemberHistoricalRole> ownWorkRoles(String domain, String assignmentId) {
        String memberId = authenticatedMemberId();
        var canonical = ownCanonicalWork(domain, assignmentId, memberId);
        if (canonical.isPresent()) {
            var snapshots = jdbc.query("""
                    SELECT history_id, after_snapshot -> 'working' ->> 'roleId' AS role_id, changed_at,
                           after_snapshot -> 'working' ->> 'version' AS work_version,
                           after_snapshot -> 'working' ->> 'status' AS working_status
                    FROM membership_schema.member_working_history
                    WHERE working_id = ? AND member_id = ?
                      AND after_snapshot -> 'working' ->> 'roleId' IS NOT NULL
                      AND (before_snapshot IS NULL OR before_snapshot -> 'working' ->> 'roleId'
                           IS DISTINCT FROM after_snapshot -> 'working' ->> 'roleId'
                           OR after_snapshot -> 'working' ->> 'status' = 'INACTIVE')
                    ORDER BY changed_at DESC, history_id DESC
                    """, (rs, index) -> {
                String revision = rs.getString("work_version");
                var time = java.time.LocalDateTime.ofInstant(rs.getTimestamp("changed_at").toInstant(),
                        java.time.ZoneOffset.UTC);
                boolean ended = "INACTIVE".equals(rs.getString("working_status"));
                return new MemberHistoricalRole(rs.getString("history_id"), rs.getString("role_id"),
                        ended ? "INACTIVE" : "ACTIVE", revision == null ? null : Long.valueOf(revision),
                        ended ? null : time, ended ? time : null);
            }, assignmentId, memberId);
            if (!snapshots.isEmpty() || "GROUP".equals(domain))
                return snapshots;
        }
        requireOwnAssignment(domain, assignmentId, memberId);
        List<MemberHistoricalRole> result = new ArrayList<>();
        for (var link : memberRoles.findByMemberIdAndWorkAssignmentIdAndWorkAssignmentDomainOrderByAssignedAtDesc(
                memberId, assignmentId, domain)) {
            result.add(new MemberHistoricalRole(link.getMembershipRoleId(), link.getRoleId(), link.getStatus(),
                    link.getAssignmentRevision(), link.getAssignedAt(), link.getRevokedAt()));
        }
        return List.copyOf(result);
    }

    @Override
    public List<WorkTermResponse> ownWorkTerms(String domain, String assignmentId) {
        String memberId = authenticatedMemberId();
        java.time.Instant now = java.time.Instant.now();
        var work = ownCanonicalWork(domain, assignmentId, memberId);
        if (work.isPresent()) {
            var row = work.get();
            return List.of(new WorkTermResponse(row.getWorkingId(), row.getVersion(), row.getWorkingStart(),
                    row.getWorkingEnd(),
                    row.getTimeZoneId(), WorkTermDates.start(row.getWorkingStart(), row.getTimeZoneId()),
                    WorkTermDates.end(row.getWorkingStart(), row.getWorkingEnd(), row.getTimeZoneId()),
                    WorkTermDates.renewalAllowed(row.getWorkingStart(), row.getWorkingEnd(), row.getTimeZoneId(), now),
                    row.getCreatedAt()));
        }
        requireOwnAssignment(domain, assignmentId, memberId);
        List<WorkTermResponse> result = new ArrayList<>();
        for (var term : workTerms.findByAssignmentDomainAndAssignmentIdOrderByRevisionDesc(domain, assignmentId)) {
            try {
                result.add(new WorkTermResponse(term.getTermId(), term.getRevision(), term.getStartDate(),
                        term.getEndDate(), term.getTimeZoneId(),
                        WorkTermDates.start(term.getStartDate(), term.getTimeZoneId()),
                        WorkTermDates.end(term.getStartDate(), term.getEndDate(), term.getTimeZoneId()),
                        WorkTermDates.renewalAllowed(term.getStartDate(), term.getEndDate(), term.getTimeZoneId(), now),
                        term.getCreatedAt()));
            } catch (IllegalArgumentException ex) {
                throw new BusinessException("WORK_TERM_STATE_INVALID", HttpStatus.CONFLICT);
            }
        }
        return List.copyOf(result);
    }

    @Override
    public Page<MembershipDto> search(Collection<String> allowedMembershipIds, MemberSearchRequest request,
            Pageable pageable) {
        if (allowedMembershipIds == null || allowedMembershipIds.isEmpty()) {
            return Page.empty(pageable);
        }
        if (request == null) {
            throw new IllegalArgumentException("MEMBER_SEARCH_REQUIRED");
        }
        Specification<Membership> specification = (member, query, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(member.get("membershipId").in(allowedMembershipIds));
            if (request.keyword() != null && !request.keyword().isBlank()) {
                String keyword = "%" + request.keyword().trim().toLowerCase(Locale.ROOT) + "%";
                conditions.add(builder.or(
                        builder.like(builder.lower(member.get("fullName")), keyword),
                        builder.like(builder.lower(member.get("email")), keyword)));
            }
            if (request.status() != null && !request.status().isBlank()) {
                conditions.add(builder.equal(member.get("status"), request.status().trim().toUpperCase(Locale.ROOT)));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        };
        return memberships.findAll(specification, pageable).map(Membership::facts);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SystemMemberDirectoryRow> systemDirectory(String level, String keyword,
            String status, String sort, boolean ascending, Pageable pageable) {
        return directory(null, level, keyword, status, sort, ascending, pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<SystemMemberDirectoryRow> directory(java.util.Collection<String> scopedSpaceIds,
            String level, String keyword, String status, String sort, boolean ascending,
            Pageable pageable) {
        if (scopedSpaceIds != null && scopedSpaceIds.isEmpty()) {
            return Page.empty(pageable);
        }
        String normalizedKeyword = keyword == null || keyword.isBlank() ? null
                : keyword.trim().toLowerCase(java.util.Locale.ROOT);
        String normalizedSort = sort == null ? "group" : sort.trim().toLowerCase(java.util.Locale.ROOT);
        var page = ascending
                ? workings.searchSystemDirectoryAsc(level, normalizedKeyword, status, normalizedSort, scopedSpaceIds, pageable)
                : workings.searchSystemDirectoryDesc(level, normalizedKeyword, status, normalizedSort, scopedSpaceIds, pageable);
        return page.map(row -> {
            MemberWorkingContext work = (MemberWorkingContext) row[0];
            Membership member = (Membership) row[1];
            String name = member.fullName();
            if (name == null || name.isBlank()) {
                name = ((member.firstName() == null ? "" : member.firstName()) + " "
                        + (member.lastName() == null ? "" : member.lastName())).trim();
            }
            return new SystemMemberDirectoryRow(member.membershipId(), name, member.email(),
                    work.getWorkingScope(), work.getWorkingSpaceId(), work.getRoleId(),
                    work.getWorkingStatus());
        });
    }
}
