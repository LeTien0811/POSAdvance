package com.posadvance.platform.finance.internal.repository;

import com.posadvance.platform.finance.internal.entity.PaymentAuditException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentAuditExceptionRepository extends JpaRepository<PaymentAuditException, UUID> {

    Optional<PaymentAuditException> findByPaymentTransactionIdAndExceptionType(UUID paymentTransactionId, String exceptionType);

    boolean existsByPaymentTransactionIdAndExceptionType(UUID paymentTransactionId, String exceptionType);

    boolean existsByOrderIdAndExceptionTypeAndPaymentTransactionIdIsNull(String orderId, String exceptionType);

    Optional<PaymentAuditException> findByOrderIdAndExceptionTypeAndPaymentTransactionIdIsNull(String orderId, String exceptionType);

    Page<PaymentAuditException> findByStoreIdIn(Collection<String> storeIds, Pageable pageable);

    Page<PaymentAuditException> findByStoreIdInAndResolutionStatus(Collection<String> storeIds, String resolutionStatus, Pageable pageable);
}

