package com.posadvance.platform.order.internal.cart;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.*;
import jakarta.persistence.LockModeType;
import java.util.*;
interface OrderCartRepository extends JpaRepository<OrderCart,UUID> {
    Optional<OrderCart> findByMerchantIdAndStoreIdAndMembershipDomainAndMembershipIdAndRequestKey(String merchant,String store,String domain,String member,String key);
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select c from OrderCart c where c.id=:id")
    Optional<OrderCart> lock(@Param("id") UUID id);
    @Query("select c from OrderCart c where c.merchantId=:merchant and c.storeId=:store and c.membershipDomain=:domain and c.membershipId=:member and c.creatorId=:creator and c.status in ('ACTIVE','PREPARED','FROZEN') and (c.expiresAt is null or c.expiresAt>:now) order by c.updatedAt desc,c.id")
    Page<OrderCart> active(@Param("merchant") String merchant,@Param("store") String store,@Param("domain") String domain,@Param("member") String member,@Param("creator") String creator,@Param("now") java.time.Instant now,Pageable page);
    // Gio hien hanh 6B-1-BE: FROZEN con han truoc ACTIVE truoc PREPARED,
    // moi nhat trong cung muc; gio FROZEN da het han khong chon (job/get
    // se don), gio qua expiresAt cung loai nhu active().
    @Query("select c from OrderCart c where c.merchantId=:merchant and c.storeId=:store and c.membershipDomain=:domain and c.membershipId=:member and c.creatorId=:creator and c.status in ('ACTIVE','PREPARED','FROZEN') and (c.expiresAt is null or c.expiresAt>:now) and (c.status<>'FROZEN' or (c.frozenExpiresAt is not null and c.frozenExpiresAt>:now)) order by case c.status when 'FROZEN' then 0 when 'ACTIVE' then 1 else 2 end,c.updatedAt desc,c.id")
    java.util.List<OrderCart> currentCandidates(@Param("merchant") String merchant,@Param("store") String store,@Param("domain") String domain,@Param("member") String member,@Param("creator") String creator,@Param("now") java.time.Instant now,Pageable page);
    @Query("select c.id from OrderCart c where c.status='FROZEN' and c.frozenExpiresAt<=:now order by c.frozenExpiresAt,c.id")
    java.util.List<UUID> findDueFrozenIds(@Param("now") java.time.Instant now,Pageable page);
}
