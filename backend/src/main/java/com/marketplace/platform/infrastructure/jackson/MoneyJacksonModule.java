package com.marketplace.platform.infrastructure.jackson;

import tools.jackson.databind.module.SimpleModule;
import com.marketplace.platform.domain.Money;

/**
 * Jackson module for the shared money representation (RULE-102, AC-006).
 */
public class MoneyJacksonModule extends SimpleModule {

    public MoneyJacksonModule() {
        super("marketplace-money");
        addSerializer(Money.class, new MoneySerializer());
        addDeserializer(Money.class, new MoneyDeserializer());
    }
}
