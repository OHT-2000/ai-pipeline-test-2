package com.marketplace.platform.infrastructure.config;

import com.marketplace.platform.infrastructure.jackson.MoneyJacksonModule;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Platform-wide serialization configuration.
 */
@Configuration
public class JacksonConfiguration {

    @Bean
    public JsonMapperBuilderCustomizer moneyModuleCustomizer() {
        return builder -> builder.addModule(new MoneyJacksonModule());
    }
}
