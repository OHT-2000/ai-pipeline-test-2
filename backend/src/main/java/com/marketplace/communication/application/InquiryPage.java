package com.marketplace.communication.application;

import java.util.List;

/** Paged inquiry list from contracts/api-v1.md §10. */
public record InquiryPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public InquiryPage {
        content = List.copyOf(content);
    }
}
