package com.presty.loan.application;

import com.presty.loan.domain.engine.LoanScheduleCalculator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes the pure Java amortization engine as a Spring bean without coupling domain.engine to Spring.
 */
@Configuration
public class LoanConfig {

    @Bean
    public LoanScheduleCalculator loanScheduleCalculator() {
        return new LoanScheduleCalculator();
    }
}
