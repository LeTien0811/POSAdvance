package com.posadvance.platform.price.internal.service;

import com.posadvance.platform.catalog.api.dto.OrderPromotionContracts.*;
import com.posadvance.platform.catalog.api.price.OrderPromotionCalculationApi;

import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;

@Service
public class OrderPromotionCalculationService implements OrderPromotionCalculationApi {
    @Override
    public Optional<Selection> select(Context context, List<Line> lines, List<Rule> rules) {
        return OrderPromotionEvaluator.select(context, lines, rules);
    }
}
