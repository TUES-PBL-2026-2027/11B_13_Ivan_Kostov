package com.wakalrm.api.alarms;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

@Entity
@Table(name = "alarms")
public class AlarmEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "group_id", nullable = false, updatable = false)
    private UUID groupId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "label", length = 100)
    private String label;

    @Column(name = "target_time", nullable = false)
    private LocalTime targetTime;

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone;

    @Column(name = "is_recurring", nullable = false)
    private boolean recurring;

    @Column(name = "one_time_date")
    private LocalDate oneTimeDate;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AlarmEntity() {
    }

    public AlarmEntity(
            UUID groupId,
            UUID userId,
            String label,
            LocalTime targetTime,
            String timezone,
            boolean recurring,
            LocalDate oneTimeDate,
            boolean enabled,
            Instant createdAt
    ) {
        this.groupId = groupId;
        this.userId = userId;
        this.label = label;
        this.targetTime = targetTime;
        this.timezone = timezone;
        this.recurring = recurring;
        this.oneTimeDate = oneTimeDate;
        this.enabled = enabled;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getGroupId() {
        return groupId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getLabel() {
        return label;
    }

    public void setLabel(String label) {
        this.label = label;
    }

    public LocalTime getTargetTime() {
        return targetTime;
    }

    public void setTargetTime(LocalTime targetTime) {
        this.targetTime = targetTime;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public boolean isRecurring() {
        return recurring;
    }

    public void setRecurring(boolean recurring) {
        this.recurring = recurring;
    }

    public LocalDate getOneTimeDate() {
        return oneTimeDate;
    }

    public void setOneTimeDate(LocalDate oneTimeDate) {
        this.oneTimeDate = oneTimeDate;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
