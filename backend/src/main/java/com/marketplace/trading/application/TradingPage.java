package com.marketplace.trading.application;

import java.util.List;

/** Paged order list. */
public record TradingPage<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public TradingPage {
        content = List.copyOf(content);
    }
}
