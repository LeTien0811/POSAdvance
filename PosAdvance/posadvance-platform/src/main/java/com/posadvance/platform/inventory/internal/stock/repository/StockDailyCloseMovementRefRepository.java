package com.posadvance.platform.inventory.internal.stock.repository;

import com.posadvance.platform.inventory.internal.stock.entity.StockDailyCloseMovementRef;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface StockDailyCloseMovementRefRepository extends JpaRepository<StockDailyCloseMovementRef, String> {

    List<StockDailyCloseMovementRef> findByDailyCloseId(String dailyCloseId);

    boolean existsByMovementId(String movementId);

    // 6A-7: khong tai toan bo ID da chot ve Java nua; loc movement da
    // thuoc ban chot khac bang NOT EXISTS ngay trong query aggregate.
}
