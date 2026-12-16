package com.marketplace.trading.domain;

/**
 * Pure auction rules (RULE-701, RULE-706, RULE-709).
 */
public final class BidPolicy {

    private BidPolicy() {
    }

    /**
     * Smallest amount the next bid must reach.
     *
     * @param startPriceMinor start price
     * @param currentHighAmountMinor current high bid amount, null when there is none
     * @param minimumIncrementMinor minimum increment
     * @param bidCount accepted bid count
     * @return minimum acceptable amount in minor units
     */
    public static long minimumAcceptable(long startPriceMinor, Long currentHighAmountMinor,
            long minimumIncrementMinor, int bidCount) {
        if (bidCount == 0 || currentHighAmountMinor == null) {
            return startPriceMinor;
        }
        return currentHighAmountMinor + minimumIncrementMinor;
    }

    /**
     * Whether the current high bid reaches the reserve (RULE-706).
     *
     * @param currentHighAmountMinor current high bid amount
     * @param reservePriceMinor optional reserve
     * @return true when there is no reserve or the high bid reaches it
     */
    public static boolean reserveMet(Long currentHighAmountMinor, Long reservePriceMinor) {
        if (reservePriceMinor == null) {
            return true;
        }
        return currentHighAmountMinor != null && currentHighAmountMinor >= reservePriceMinor;
    }

    /**
     * Whether a rejected amount lost a race for the same amount (RULE-709).
     *
     * @param amountMinor rejected amount
     * @param currentHighAmountMinor current high bid amount
     * @param bidCount accepted bid count
     * @return true when another bid took exactly this amount
     */
    public static boolean lostSameAmountRace(long amountMinor, Long currentHighAmountMinor, int bidCount) {
        return bidCount > 0 && currentHighAmountMinor != null && currentHighAmountMinor == amountMinor;
    }

    /**
     * Masks a bidder name for public output ("Jane" to "J***e").
     *
     * @param displayName display name, may be null
     * @return masked name without any account identifier
     */
    public static String maskDisplayName(String displayName) {
        if (displayName == null || displayName.isBlank()) {
            return "***";
        }
        String firstToken = displayName.trim().split("\\s+")[0];
        if (firstToken.length() <= 1) {
            return firstToken + "***";
        }
        return firstToken.charAt(0) + "***" + firstToken.charAt(firstToken.length() - 1);
    }
}
