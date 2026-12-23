package com.wakalrm.scheduler.sweep;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically executes all four alarm lifecycle sweeps.
 * Each sweep runs in its own transaction so an error in one sweep cannot block the others.
 */
@Component
@ConditionalOnProperty(name = "wakalrm.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class AlarmSweepScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlarmSweepScheduler.class);

    private final AlarmSweepService sweepService;

    public AlarmSweepScheduler(AlarmSweepService sweepService) {
        this.sweepService = sweepService;
    }

    @Scheduled(fixedDelayString = "${wakalrm.scheduler.poll-interval-ms:1000}")
    public void tick() {
        runSafely("sweepDueAlarms", sweepService::sweepDueAlarms);
        runSafely("sweepGracePeriodExpired", sweepService::sweepGracePeriodExpired);
        runSafely("sweepSolvingIdleTimeouts", sweepService::sweepSolvingIdleTimeouts);
        runSafely("sweepCriticalEscalations", sweepService::sweepCriticalEscalations);
    }

    private static void runSafely(String name, Runnable action) {
        try {
            action.run();
        } catch (Exception ex) {
            log.error("Scheduler sweep {} failed: {}", name, ex.getMessage(), ex);
        }
    }
}
