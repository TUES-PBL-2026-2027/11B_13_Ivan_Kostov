package com.wakalrm.api.challenges;

import com.wakalrm.core.challenge.ChallengeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "challenge_attempts")
public class ChallengeAttemptEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "alarm_instance_id", nullable = false, updatable = false)
    private UUID alarmInstanceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "challenge_type", nullable = false, length = 20, updatable = false)
    private ChallengeType challengeType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload_json", nullable = false, columnDefinition = "jsonb")
    private String payloadJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 15)
    private ChallengeAttemptStatus status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ChallengeAttemptEntity() {
    }

    public ChallengeAttemptEntity(
            UUID alarmInstanceId,
            ChallengeType challengeType,
            String payloadJson,
            ChallengeAttemptStatus status,
            Instant startedAt
    ) {
        this.alarmInstanceId = alarmInstanceId;
        this.challengeType = challengeType;
        this.payloadJson = payloadJson;
        this.status = status;
        this.startedAt = startedAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getAlarmInstanceId() {
        return alarmInstanceId;
    }

    public ChallengeType getChallengeType() {
        return challengeType;
    }

    public String getPayloadJson() {
        return payloadJson;
    }

    public ChallengeAttemptStatus getStatus() {
        return status;
    }

    public void setStatus(ChallengeAttemptStatus status) {
        this.status = status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }
}
