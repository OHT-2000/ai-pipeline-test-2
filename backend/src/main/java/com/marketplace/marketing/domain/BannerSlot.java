package com.marketplace.marketing.domain;

import java.util.Optional;

/**
 * Banner placements and how many banners a slot may serve (RULE-1101).
 */
public enum BannerSlot {
    HOME_HERO(1),
    CATALOG_SIDE(3),
    LISTING_DETAIL(3);

    private final int maxServing;

    BannerSlot(int maxServing) {
        this.maxServing = maxServing;
    }

    /**
     * Maximum number of banners served for this slot.
     *
     * @return 1 for the home hero, 3 for the other slots
     */
    public int maxServing() {
        return maxServing;
    }

    /**
     * Parses a contract slot value.
     *
     * @param value raw value
     * @return the slot when recognised
     */
    public static Optional<BannerSlot> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
