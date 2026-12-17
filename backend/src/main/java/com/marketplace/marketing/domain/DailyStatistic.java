package com.marketplace.marketing.domain;

import java.time.LocalDate;

/**
 * Aggregate impression and click counters for one UTC day (DB-023).
 *
 * @param date UTC day
 * @param impressions impression count
 * @param clicks click count
 */
public record DailyStatistic(LocalDate date, long impressions, long clicks) {
}
