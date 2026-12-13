package com.posadvance.platform.inventory.internal.inventory.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Single pagination guard for inventory read endpoints: page is floored at 0
 * and size is clamped to [1, 100] (same bound as Category/Product read APIs),
 * so invalid client input can neither throw a 500 nor force an unbounded query.
 * Caller sort is preserved; services add their own stable tie-breaker.
 */
public final class InventoryPageable {

    public static final int MAX_PAGE_SIZE = 100;

    private InventoryPageable() {
    }

    public static Pageable of(int page, int size) {
        return PageRequest.of(Math.max(page, 0), clampSize(size));
    }

    public static Pageable of(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), clampSize(size),
                sort == null ? Sort.unsorted() : sort);
    }

    /** Normalize an already-built Pageable (null/unpaged -> first page, size 20). */
    public static Pageable normalize(Pageable pageable, Sort defaultSort) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20, defaultSort == null ? Sort.unsorted() : defaultSort);
        }
        Sort sort = pageable.getSort().isSorted() ? pageable.getSort()
                : (defaultSort == null ? Sort.unsorted() : defaultSort);
        return PageRequest.of(Math.max(pageable.getPageNumber(), 0),
                clampSize(pageable.getPageSize()), sort);
    }

    private static int clampSize(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }
}
