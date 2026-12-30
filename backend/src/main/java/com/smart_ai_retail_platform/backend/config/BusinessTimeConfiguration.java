package com.smart_ai_retail_platform.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class BusinessTimeConfiguration {

    @Bean
    public Clock businessClock(@Value("${app.business-time-zone}") String businessTimeZone) {
        return Clock.system(ZoneId.of(businessTimeZone));
    }
}
