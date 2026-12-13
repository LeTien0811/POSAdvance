package com.posadvance.platform.order.internal.cart;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
interface OrderCartEventRepository extends JpaRepository<OrderCartEvent,UUID> {}
