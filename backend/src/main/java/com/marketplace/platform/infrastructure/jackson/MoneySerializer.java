package com.marketplace.platform.infrastructure.jackson;

import com.marketplace.platform.domain.Money;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/**
 * Serializes money as {@code amountMinor} plus ISO currency code (AC-006).
 */
public class MoneySerializer extends ValueSerializer<Money> {

    @Override
    public void serialize(Money value, JsonGenerator generator, SerializationContext context) throws JacksonException {
        generator.writeStartObject();
        generator.writeName("amountMinor");
        generator.writeNumber(value.amountMinor());
        generator.writeName("currency");
        generator.writeString(value.currency().getCurrencyCode());
        generator.writeEndObject();
    }
}
