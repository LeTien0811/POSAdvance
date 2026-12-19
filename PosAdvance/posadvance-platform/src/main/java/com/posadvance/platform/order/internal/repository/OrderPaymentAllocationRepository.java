package com.posadvance.platform.order.internal.repository;

import com.posadvance.platform.order.internal.entity.OrderPaymentAllocation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderPaymentAllocationRepository extends JpaRepository<OrderPaymentAllocation, UUID> {

    List<OrderPaymentAllocation> findByOrderIdOrderBySequenceNoAsc(UUID orderId);
}
