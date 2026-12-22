package com.wakalrm.api.alarms;

import com.wakalrm.core.alarm.AlarmStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "alarm_instances")
public class AlarmInstanceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "alarm_id", nullable = false, updatable = false)
    private UUID alarmId;

    @Column(name = "scheduled_for", nullable = false)
    private Instant scheduledFor;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AlarmStatus status;

    @Column(name = "ring_started_at")
    private Instant ringStartedAt;

    @Column(name = "oversleep_started_at")
    private Instant oversleepStartedAt;

    @Column(name = "last_activity_at")
    private Instant lastActivityAt;

    @Column(name = "woken_up_at")
    private Instant wokenUpAt;

    @Version
    @Column(name = "version", nullable = false)
    private int version;

    protected AlarmInstanceEntity() {
    }

    public AlarmInstanceEntity(UUID alarmId, Instant scheduledFor, AlarmStatus status) {
        this.alarmId = alarmId;
        this.scheduledFor = scheduledFor;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAlarmId() {
        return alarmId;
    }

    public Instant getScheduledFor() {
        return scheduledFor;
    }

    public AlarmStatus getStatus() {
        return status;
    }

    public void setStatus(AlarmStatus status) {
        this.status = status;
    }

    public Instant getRingStartedAt() {
        return ringStartedAt;
    }

    public void setRingStartedAt(Instant ringStartedAt) {
        this.ringStartedAt = ringStartedAt;
    }

    public Instant getOversleepStartedAt() {
        return oversleepStartedAt;
    }

    public void setOversleepStartedAt(Instant oversleepStartedAt) {
        this.oversleepStartedAt = oversleepStartedAt;
    }

    public Instant getLastActivityAt() {
        return lastActivityAt;
    }

    public void setLastActivityAt(Instant lastActivityAt) {
        this.lastActivityAt = lastActivityAt;
    }

    public Instant getWokenUpAt() {
        return wokenUpAt;
    }

    public void setWokenUpAt(Instant wokenUpAt) {
        this.wokenUpAt = wokenUpAt;
    }

    public int getVersion() {
        return version;
    }
}
