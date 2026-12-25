package com.wakalrm.api.nudges;

import com.wakalrm.core.alarm.NudgeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "nudges")
public class NudgeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "alarm_instance_id", nullable = false, updatable = false)
    private UUID alarmInstanceId;

    @Column(name = "sender_id", nullable = false, updatable = false)
    private UUID senderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "nudge_type", nullable = false, length = 10, updatable = false)
    private NudgeType nudgeType;

    @Column(name = "sound_id", updatable = false)
    private UUID soundId;

    @Column(name = "sent_at", nullable = false, updatable = false)
    private Instant sentAt;

    protected NudgeEntity() {
    }

    public NudgeEntity(
            UUID alarmInstanceId,
            UUID senderId,
            NudgeType nudgeType,
            UUID soundId,
            Instant sentAt
    ) {
        this.alarmInstanceId = alarmInstanceId;
        this.senderId = senderId;
        this.nudgeType = nudgeType;
        this.soundId = soundId;
        this.sentAt = sentAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAlarmInstanceId() {
        return alarmInstanceId;
    }

    public UUID getSenderId() {
        return senderId;
    }

    public NudgeType getNudgeType() {
        return nudgeType;
    }

    public UUID getSoundId() {
        return soundId;
    }

    public Instant getSentAt() {
        return sentAt;
    }
}
