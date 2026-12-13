package com.marketplace.platform.domain;

import java.util.Currency;
import java.util.Objects;

/**
 * Integer minor-unit money value object (RULE-102, ADR-002).
 *
 * <p>Floating point is never used for money. The JSON representation is
 * {@code {"amountMinor": <long>, "currency": "EUR"}}.
 */
public record Money(long amountMinor, Currency currency) implements Comparable<Money> {

    public static final Currency EUR = Currency.getInstance("EUR");

    public Money {
        Objects.requireNonNull(currency, "currency");
        if (!EUR.equals(currency)) {
            throw new IllegalArgumentException("only EUR is supported");
        }
        if (amountMinor < 0) {
            throw new IllegalArgumentException("amountMinor must not be negative");
        }
    }

    public static Money eur(long amountMinor) {
        return new Money(amountMinor, EUR);
    }

    public static Money zero(Currency currency) {
        return new Money(0L, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(amountMinor, other.amountMinor), currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        long difference = Math.subtractExact(amountMinor, other.amountMinor);
        if (difference < 0) {
            throw new IllegalArgumentException("result must not be negative");
        }
        return new Money(difference, currency);
    }

    public boolean isZero() {
        return amountMinor == 0L;
    }

    public boolean isGreaterThan(Money other) {
        requireSameCurrency(other);
        return amountMinor > other.amountMinor;
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "other");
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("currency mismatch");
        }
    }

    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return Long.compare(amountMinor, other.amountMinor);
    }

    @Override
    public String toString() {
        return amountMinor + " " + currency.getCurrencyCode();
    }
}
