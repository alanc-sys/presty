package com.presty.creditprofile.application;

import com.presty.creditprofile.domain.engine.CreditScoreCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CreditProfileConfig {

    @Bean
    public CreditScoreCalculator creditScoreCalculator() {
        return new CreditScoreCalculator();
    }
}
