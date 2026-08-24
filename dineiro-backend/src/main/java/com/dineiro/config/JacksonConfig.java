package com.dineiro.config;

import java.math.BigDecimal;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/**
 * §6 contract: monetary values ({@code value}, {@code balance},
 * {@code initial_balance}, {@code exchange_rate_to_base}) are serialized as
 * decimal strings (e.g. {@code "150.75"}) to avoid floating-point precision
 * loss. Deserialization accepts both strings and numbers (Jackson coercion).
 */
@Configuration
public class JacksonConfig {

    @Bean
    public SimpleModule decimalStringModule() {
        SimpleModule module = new SimpleModule("decimalStringModule");
        module.addSerializer(BigDecimal.class, new ValueSerializer<>() {
            @Override
            public void serialize(BigDecimal value, JsonGenerator gen, SerializationContext ctxt)
                    throws JacksonException {
                gen.writeString(value.toPlainString());
            }
        });
        return module;
    }
}
