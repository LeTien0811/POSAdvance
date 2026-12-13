package com.posadvance.platform.workflow.internal.persistence;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import java.util.*;
public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest,String> {
    List<ApprovalRequest> findByCommandTypeAndProposalHash(String commandType, String proposalHash);
    List<ApprovalRequest> findByCommandTypeAndProposalHashAndStatusIn(
            String commandType, String proposalHash, Collection<String> states);
    Optional<ApprovalRequest> findByRequestKey(String requestKey);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from ApprovalRequest r where r.requestKey=:key") Optional<ApprovalRequest> lockByKey(String key);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from ApprovalRequest r where r.requestId=:id") Optional<ApprovalRequest> lockById(String id);
    List<ApprovalRequest> findByMerchantIdAndRequesterUserIdNotAndStatusInOrderByCreatedAtAsc(String merchant,String requester,Collection<String> states,org.springframework.data.domain.Pageable page);
    List<ApprovalRequest> findByMerchantIdAndStoreIdAndRequesterUserIdNotAndStatusInOrderByCreatedAtAsc(String merchant,String store,String requester,Collection<String> states,org.springframework.data.domain.Pageable page);
    List<ApprovalRequest> findByGroupIdAndRequesterUserIdNotAndStatusInOrderByCreatedAtAsc(
            String groupId, String requester, Collection<String> states, org.springframework.data.domain.Pageable page);
    @Query("""
            select r from ApprovalRequest r
            where r.status = 'PENDING_APPROVAL' and (:type is null or r.commandType = :type)
              and ((:groupId is not null and r.groupId = :groupId)
                or (:merchant is not null and r.merchantId = :merchant and (:store is null or r.storeId = :store)))
            order by r.createdAt, r.requestId
            """)
    List<ApprovalRequest> findPendingForReview(
            @org.springframework.data.repository.query.Param("type") String type,
            @org.springframework.data.repository.query.Param("groupId") String groupId,
            @org.springframework.data.repository.query.Param("merchant") String merchant,
            @org.springframework.data.repository.query.Param("store") String store,
            org.springframework.data.domain.Pageable page);
    List<ApprovalRequest> findByStatusInOrderByCreatedAtAsc(Collection<String> states,org.springframework.data.domain.Pageable page);
    @Query("select r from ApprovalRequest r where r.status in :states and r.expiresAt<=:now order by r.expiresAt,r.requestId")
    List<ApprovalRequest> findDue(@org.springframework.data.repository.query.Param("states") Collection<String> states,@org.springframework.data.repository.query.Param("now") java.time.Instant now,org.springframework.data.domain.Pageable page);
    List<ApprovalRequest> findByMerchantIdAndRequesterMembershipIdOrderByCreatedAtDesc(String merchantId,String membershipId);
}
