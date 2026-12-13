package com.posadvance.platform.order.internal.credit;
import java.util.*; import org.springframework.data.jpa.repository.JpaRepository;
public interface OrderCreditObligationRepository extends JpaRepository<OrderCreditObligation,UUID> {
    Optional<OrderCreditObligation> findByMerchantIdAndSourceKey(String m,String s);
    boolean existsByMerchantIdAndStatusIn(String m,Collection<String> statuses);
}
