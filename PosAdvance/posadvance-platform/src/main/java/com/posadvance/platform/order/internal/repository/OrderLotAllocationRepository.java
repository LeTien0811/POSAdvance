package com.posadvance.platform.order.internal.repository;

import com.posadvance.platform.order.internal.entity.OrderLotAllocation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface OrderLotAllocationRepository extends JpaRepository<OrderLotAllocation, String> {

    List<OrderLotAllocation> findByOrderId(UUID orderId);

    List<OrderLotAllocation> findByOrderItemId(UUID orderItemId);
}
