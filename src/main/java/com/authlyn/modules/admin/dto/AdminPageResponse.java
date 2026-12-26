package com.authlyn.modules.admin.dto;

import java.util.List;

import org.springframework.data.domain.Page;

public record AdminPageResponse<T>(
        List<T> items,
        int page,
        int size,
        long totalItems,
        int totalPages
) {
    /** {@code items} are the page's rows already mapped to DTOs. */
    public static <T> AdminPageResponse<T> of(Page<?> page, List<T> items) {
        return new AdminPageResponse<>(items, page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
