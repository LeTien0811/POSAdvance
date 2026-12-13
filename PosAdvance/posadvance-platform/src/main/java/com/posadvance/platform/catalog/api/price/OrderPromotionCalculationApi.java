package com.posadvance.platform.catalog.api.price;

import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.Context;
import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.Line;
import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.Rule;
import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.Selection;

import java.util.List;
import java.util.Optional;

/**
 * Pure order-level Promotion selection. The caller owns authorization and
 * must provide verified context/lines/rules; selection does not reserve or
 * commit Promotion usage.
 */
public interface OrderPromotionCalculationApi {

    Optional<Selection> select(Context context, List<Line> lines, List<Rule> rules);
}
