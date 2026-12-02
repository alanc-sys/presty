package com.presty.delinquency.scheduler;

import com.presty.delinquency.DelinquencyRunResult;
import com.presty.delinquency.application.DelinquencyService;
import com.presty.shared.time.BusinessClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs daily at 00:05 America/Argentina/Buenos_Aires to accrue late fees idempotently.
 */
@Component
public class LateFeeScheduler {

    private static final Logger log = LoggerFactory.getLogger(LateFeeScheduler.class);

    private final DelinquencyService delinquencyService;
    private final BusinessClock clock;

    public LateFeeScheduler(DelinquencyService delinquencyService, BusinessClock clock) {
        this.delinquencyService = delinquencyService;
        this.clock = clock;
    }

    @Scheduled(cron = "0 5 0 * * *", zone = "America/Argentina/Buenos_Aires")
    public void runDailyLateFeeAccrual() {
        DelinquencyRunResult result = delinquencyService.accrueDailyLateFees(clock.today());
        log.info(
                "Daily late fee accrual completed for {}: loans={}, accruals={}, totalAccrued={}",
                result.runDate(),
                result.loansProcessed(),
                result.accrualsCreated(),
                result.totalAccruedAmount()
        );
    }
}
