package com.wakalrm.core.realtime;

import com.wakalrm.core.alarm.AlarmTimingPolicy;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealtimeContractTest {

    @Test
    void timingPolicySnapshotRoundTripsDefaultAndDemoPolicies() {
        TimingPolicySnapshot defaultSnap = TimingPolicySnapshot.from(AlarmTimingPolicy.DEFAULT);
        assertEquals(60, defaultSnap.gracePeriodSeconds());
        assertEquals(120, defaultSnap.idleTimeoutSeconds());
        assertEquals(300, defaultSnap.criticalOversleepSeconds());
        assertTrue(defaultSnap.isDefaultPolicy());
        assertEquals(AlarmTimingPolicy.DEFAULT, defaultSnap.toPolicy());

        TimingPolicySnapshot demoSnap = TimingPolicySnapshot.from(AlarmTimingPolicy.demo());
        assertEquals(5, demoSnap.gracePeriodSeconds());
        assertEquals(10, demoSnap.idleTimeoutSeconds());
        assertEquals(20, demoSnap.criticalOversleepSeconds());
        assertFalse(demoSnap.isDefaultPolicy());
        assertEquals(AlarmTimingPolicy.demo(), demoSnap.toPolicy());

        TimingPolicySnapshot custom = new TimingPolicySnapshot(3, 8, 15);
        assertEquals(new AlarmTimingPolicy(Duration.ofSeconds(3), Duration.ofSeconds(8), Duration.ofSeconds(15)),
                custom.toPolicy());
    }

    @Test
    void timingPolicySnapshotRejectsNonPositiveDurations() {
        assertThrows(IllegalArgumentException.class, () -> new TimingPolicySnapshot(0, 10, 20));
        assertThrows(IllegalArgumentException.class, () -> new TimingPolicySnapshot(5, -1, 20));
        assertThrows(IllegalArgumentException.class, () -> new TimingPolicySnapshot(5, 10, 0));
    }

    @Test
    void groupTopicFormatsExpectedStompDestination() {
        UUID groupId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        assertEquals("/topic/groups/11111111-2222-3333-4444-555555555555", RealtimeChannels.groupTopic(groupId));
    }
}
