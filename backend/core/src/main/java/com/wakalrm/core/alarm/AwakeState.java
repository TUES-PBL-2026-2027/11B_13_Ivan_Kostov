package com.wakalrm.core.alarm;

/**
 * Terminal state reached once the user successfully solves a wake-up challenge.
 * No further state transitions, nudges, or emergency calls are allowed.
 */
public final class AwakeState implements AlarmState {

    public static final AwakeState INSTANCE = new AwakeState();

    private AwakeState() {
    }

    @Override
    public AlarmStatus status() {
        return AlarmStatus.AWAKE;
    }

    @Override
    public boolean isTerminal() {
        return true;
    }
}
