package com.presty.payment.application;

import com.presty.payment.domain.engine.PaymentWaterfallEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes the pure Java PaymentWaterfallEngine as a Spring bean without coupling domain.engine to Spring.
 */
@Configuration
public class PaymentConfig {

    @Bean
    public PaymentWaterfallEngine paymentWaterfallEngine() {
        return new PaymentWaterfallEngine();
    }
}
