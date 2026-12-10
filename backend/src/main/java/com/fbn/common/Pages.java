package com.fbn.common;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

public final class Pages {
    private Pages() {}

    /** Builds a bounded Pageable; sort fields are whitelisted to avoid arbitrary property access. */
    public static Pageable of(int page, int size, String sort, Set<String> allowedSort, String defaultSort) {
        int p = Math.max(0, page);
        int s = Math.min(Math.max(1, size), 200);
        String field = defaultSort;
        Sort.Direction dir = Sort.Direction.DESC;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            if (allowedSort.contains(parts[0])) field = parts[0];
            if (parts.length > 1 && parts[1].equalsIgnoreCase("asc")) dir = Sort.Direction.ASC;
        }
        return PageRequest.of(p, s, Sort.by(dir, field));
    }
}
