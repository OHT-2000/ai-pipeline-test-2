package com.marketplace.platform.infrastructure.jackson;

import com.marketplace.platform.domain.Money;
import java.util.Currency;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ValueDeserializer;

/**
 * Reads money from {@code amountMinor} plus ISO currency code (AC-006).
 */
public class MoneyDeserializer extends ValueDeserializer<Money> {

    @Override
    public Money deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
        JsonNode node = context.readTree(parser);
        JsonNode amount = node.get("amountMinor");
        JsonNode currency = node.get("currency");
        if (amount == null || !amount.canConvertToLong() || currency == null || currency.asText().isBlank()) {
            return (Money) context.handleUnexpectedToken(Money.class, parser);
        }
        try {
            return new Money(amount.asLong(), Currency.getInstance(currency.asText()));
        } catch (IllegalArgumentException ex) {
            return (Money) context.handleUnexpectedToken(Money.class, parser);
        }
    }
}
