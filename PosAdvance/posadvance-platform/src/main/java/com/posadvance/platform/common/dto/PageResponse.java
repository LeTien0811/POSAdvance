package com.posadvance.platform.common.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/**
 * DTO phân trang ổn định cho API công khai (BUG-005).
 * Giữ nguyên cấu trúc JSON phẳng đang được toàn bộ Frontend sử dụng
 * (content, totalElements, totalPages, number, size, numberOfElements, first, last, empty)
 * nhằm tránh serialize trực tiếp Spring Data PageImpl và không phá vỡ contract hiện hành.
 */
public record PageResponse<T>(
        List<T> content,
        long totalElements,
        int totalPages,
        int number,
        int size,
        int numberOfElements,
        boolean first,
        boolean last,
        boolean empty
) {
    public static <T> PageResponse<T> from(Page<T> page) {
        if (page == null) {
            return new PageResponse<>(List.of(), 0L, 0, 0, 0, 0, true, true, true);
        }
        return new PageResponse<>(
                List.copyOf(page.getContent()),
                page.getTotalElements(),
                page.getTotalPages(),
                page.getNumber(),
                page.getSize(),
                page.getNumberOfElements(),
                page.isFirst(),
                page.isLast(),
                page.isEmpty()
        );
    }
}
