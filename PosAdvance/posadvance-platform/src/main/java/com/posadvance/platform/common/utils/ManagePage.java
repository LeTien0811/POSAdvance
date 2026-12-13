package com.posadvance.platform.common.utils;

import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

public class ManagePage {

    public static Pageable buildPageable(int page, int size, String sort) {
        int validSize = Math.min(Math.max(1, size), 100);
        Pageable pageable = PageRequest.of(Math.max(0, page), validSize, ManagePage.parseSort(sort));
        return pageable;
    }

    public static Sort parseSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by("joinedAt").ascending();
        }
        String[] parts = sortParam.split(",");
        String property = parts[0].trim();
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim())) {
            direction = Sort.Direction.DESC;
        }

        Set<String> allowedProperties = Set.of("joinedAt", "effectiveFrom", "effectiveTo");
        if (!allowedProperties.contains(property)) {
            property = "joinedAt";
        }
        return Sort.by(direction, property);
    }
}
