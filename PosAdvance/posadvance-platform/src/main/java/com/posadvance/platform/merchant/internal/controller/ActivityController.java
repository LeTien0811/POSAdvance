package com.posadvance.platform.merchant.internal.controller;

import com.posadvance.platform.common.ratelimit.RateLimit;
import com.posadvance.platform.merchant.internal.entity.BusinessActivities;
import com.posadvance.platform.merchant.internal.service.activities.BusinessActivitiesService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/business-activities")
@RequiredArgsConstructor
@Slf4j
public class ActivityController {
    private final BusinessActivitiesService businessActivitiesService;

    @GetMapping
    @RateLimit(value = "merchant-activities", limit = 10, period = 60)
    public ResponseEntity<Page<BusinessActivities>> getActivities(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(businessActivitiesService.getAllActivities(pageable));
    }
}
