package com.marketplace.platform.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Currency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("feature-001")
@DisplayName("RULE-102: integer minor-unit money")
class MoneyTest {

    @Test
    @DisplayName("AC-006: money exposes amountMinor and currency")
    void money_exposesMinorAmountAndCurrency() {
        Money money = Money.eur(1999);

        assertThat(money.amountMinor()).isEqualTo(1999);
        assertThat(money.currency()).isEqualTo(Currency.getInstance("EUR"));
        assertThat(money.isZero()).isFalse();
    }

    @Test
    @DisplayName("RULE-102: arithmetic keeps minor units exact")
    void arithmetic_keepsMinorUnitsExact() {
        assertThat(Money.eur(1000).plus(Money.eur(250))).isEqualTo(Money.eur(1250));
        assertThat(Money.eur(1000).minus(Money.eur(250))).isEqualTo(Money.eur(750));
        assertThat(Money.zero(Money.EUR).isZero()).isTrue();
        assertThat(Money.eur(1000).isGreaterThan(Money.eur(999))).isTrue();
        assertThat(Money.eur(1000).compareTo(Money.eur(2000))).isNegative();
    }

    @Test
    @DisplayName("RULE-102: negative amounts are rejected")
    void negativeAmounts_areRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> Money.eur(-1));
    }

    @Test
    @DisplayName("RULE-102: mixed currencies are rejected")
    void mixedCurrencies_areRejected() {
        Money dollars = new Money(100, Currency.getInstance("USD"));

        assertThatIllegalArgumentException().isThrownBy(() -> Money.eur(100).plus(dollars));
        assertThatIllegalArgumentException().isThrownBy(() -> Money.eur(100).minus(dollars));
        assertThatIllegalArgumentException().isThrownBy(() -> Money.eur(100).compareTo(dollars));
    }

    @Test
    @DisplayName("RULE-102: subtraction below zero is rejected")
    void subtractionBelowZero_isRejected() {
        assertThatIllegalArgumentException().isThrownBy(() -> Money.eur(100).minus(Money.eur(200)));
    }
}
