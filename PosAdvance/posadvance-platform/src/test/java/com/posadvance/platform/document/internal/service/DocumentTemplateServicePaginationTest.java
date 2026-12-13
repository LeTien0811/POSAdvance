package com.posadvance.platform.document.internal.service;

import com.posadvance.platform.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression lock (test source only, NOT RUN): document template reads must
 * bound paging (null/unpaged default, size clamped 1..100, negative page
 * rejected) instead of forwarding an unbounded Pageable to the repository.
 */
class DocumentTemplateServicePaginationTest {

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.ASC, "code", "templateId");

    @Test
    void nullAndUnpagedDefaultToFirstPage() {
        assertEquals(20, DocumentTemplateService.boundedPageable(null, DEFAULT_SORT).getPageSize());
        assertEquals(0, DocumentTemplateService.boundedPageable(Pageable.unpaged(), DEFAULT_SORT).getPageNumber());
    }

    @Test
    void oversizedPageIsClampedTo100() {
        var pageable = DocumentTemplateService.boundedPageable(PageRequest.of(2, 100000), DEFAULT_SORT);
        assertEquals(2, pageable.getPageNumber());
        assertEquals(100, pageable.getPageSize());
        assertEquals(DEFAULT_SORT, pageable.getSort());
    }

    @Test
    void callerSortIsPreserved() {
        Sort caller = Sort.by(Sort.Direction.DESC, "updatedAt");
        var pageable = DocumentTemplateService.boundedPageable(PageRequest.of(0, 10, caller), DEFAULT_SORT);
        assertEquals(caller, pageable.getSort());
    }

    @Test
    void negativePageIsRejected() {
        // PageRequest.of itself rejects negative pages; boundedPageable must also
        // fail closed for any Pageable implementation reporting a negative page.
        Pageable negative = new Pageable() {
            public int getPageNumber() { return -1; }
            public int getPageSize() { return 10; }
            public long getOffset() { return -10; }
            public Sort getSort() { return Sort.unsorted(); }
            public Pageable next() { return this; }
            public Pageable previousOrFirst() { return this; }
            public Pageable first() { return this; }
            public Pageable withPage(int pageNumber) { return this; }
            public boolean hasPrevious() { return false; }
        };
        assertThrows(BusinessException.class,
                () -> DocumentTemplateService.boundedPageable(negative, DEFAULT_SORT));
    }
}
