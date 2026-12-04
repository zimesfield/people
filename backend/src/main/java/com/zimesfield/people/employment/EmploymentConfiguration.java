package com.zimesfield.people.employment;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
class EmploymentConfiguration {
    @Bean
    Clock peopleClock() {
        return Clock.systemUTC();
    }
}
