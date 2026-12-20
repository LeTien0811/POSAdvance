package com.posadvance.platform.customer.internal;
import java.util.*; import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface CustomerProfileRepository extends JpaRepository<CustomerProfile,UUID> {
    List<CustomerProfile> findByMerchantIdAndNormalizedNameAndNormalizedPhone(String m,String n,String p);
    List<CustomerProfile> findByMerchantIdAndNormalizedPhone(String m,String p);
    boolean existsByIdAndMerchantId(UUID id,String merchantId);
    interface CustomerName {
        UUID getId();
        String getName();
    }
    @Query("select c.id as id, c.name as name from CustomerProfile c where c.merchantId=:merchant and c.id in :ids")
    List<CustomerName> findNamesInMerchant(@Param("merchant") String merchant,
            @Param("ids") Collection<UUID> ids);
    // Tim khach hien huu chi doc 6B-1-BE: ten chuan hoa chua tu khoa
    // hoac SDT chuan hoa chua chuoi so; sentinel rong = khong loc.
    // Tu khoa da duoc service bo ky tu wildcard LIKE (% _ \).
    @Query("select c from CustomerProfile c where c.merchantId=:merchant "
        + "and ((:nameKeyword='' and :phoneKeyword='') "
        + "or (:nameKeyword<>'' and c.normalizedName like concat('%',:nameKeyword,'%')) "
        + "or (:phoneKeyword<>'' and c.normalizedPhone like concat('%',:phoneKeyword,'%'))) "
        + "order by c.name asc,c.id asc")
    Page<CustomerProfile> searchExisting(@Param("merchant") String merchant,
        @Param("nameKeyword") String nameKeyword,
        @Param("phoneKeyword") String phoneKeyword, Pageable pageable);
}
