package com.aero.common;

import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.datatype.guava.GuavaModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers Jackson support for Guava ImmutableList, ImmutableMap, and ImmutableSet in request/response DTOs.
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Module guavaModule() {
        return new GuavaModule();
    }
}
