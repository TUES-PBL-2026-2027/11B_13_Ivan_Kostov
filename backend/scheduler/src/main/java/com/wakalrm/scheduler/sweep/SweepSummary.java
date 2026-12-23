package com.wakalrm.scheduler.sweep;

public record SweepSummary(
        int triggered,
        int overslept,
        int timedOut,
        int escalated
) {

    public int total() {
        return triggered + overslept + timedOut + escalated;
    }
}
