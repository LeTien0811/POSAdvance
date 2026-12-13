package com.posadvance.platform.order.internal.servicequeue;
import java.util.UUID; import org.springframework.data.jpa.repository.JpaRepository;
public interface ServiceTaskHandoverRepository extends JpaRepository<ServiceTaskHandover,UUID> {}
