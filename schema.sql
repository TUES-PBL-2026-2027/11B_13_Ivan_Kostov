-- WakAlrm - PostgreSQL 16 Database Schema (Phase 1.2)
-- Designed in 3NF with composite foreign keys, domain CHECK constraints,
-- partial indexes for scheduler queries, and reporting views.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. Users
CREATE TABLE users (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email                 VARCHAR(255) NOT NULL UNIQUE,
    username              VARCHAR(50)  NOT NULL UNIQUE,
    password_hash         VARCHAR(255) NOT NULL,
    phone_number          VARCHAR(20)  NULL,
    allow_emergency_calls BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_users_phone_format
        CHECK (phone_number IS NULL OR phone_number ~ '^\+[1-9][0-9]{7,14}$'),
    CONSTRAINT chk_users_call_opt_in_requires_phone
        CHECK (NOT allow_emergency_calls OR phone_number IS NOT NULL)
);

-- 2. Groups
CREATE TABLE groups (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(100) NOT NULL,
    invite_code VARCHAR(16)  NOT NULL UNIQUE,
    created_by  UUID         NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 3. Group Members (M:N junction between users and groups)
CREATE TABLE group_members (
    group_id  UUID        NOT NULL REFERENCES groups(id) ON DELETE CASCADE,
    user_id   UUID        NOT NULL REFERENCES users(id)  ON DELETE CASCADE,
    role      VARCHAR(10) NOT NULL DEFAULT 'MEMBER',
    joined_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    PRIMARY KEY (group_id, user_id),
    CONSTRAINT chk_group_members_role
        CHECK (role IN ('OWNER', 'MEMBER'))
);

-- 4. Alarms (personal alarm definitions scoped to a group membership)
CREATE TABLE alarms (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id      UUID         NOT NULL,
    user_id       UUID         NOT NULL,
    label         VARCHAR(100) NULL,
    target_time   TIME         NOT NULL,
    timezone      VARCHAR(64)  NOT NULL DEFAULT 'Europe/Sofia',
    is_recurring  BOOLEAN      NOT NULL DEFAULT TRUE,
    one_time_date DATE         NULL,
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_alarms_membership
        FOREIGN KEY (group_id, user_id)
        REFERENCES group_members(group_id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT chk_alarms_recurrence_mode
        CHECK (
            (is_recurring = TRUE  AND one_time_date IS NULL) OR
            (is_recurring = FALSE AND one_time_date IS NOT NULL)
        )
);

-- 5. Alarm Days (1NF table for recurring weekdays: 1 = Monday .. 7 = Sunday)
CREATE TABLE alarm_days (
    alarm_id    UUID     NOT NULL REFERENCES alarms(id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL,

    PRIMARY KEY (alarm_id, day_of_week),
    CONSTRAINT chk_alarm_days_range
        CHECK (day_of_week BETWEEN 1 AND 7)
);

-- 6. Alarm Instances (each scheduled daily wake-up occurrence)
-- Note: user_id is intentionally omitted for 3NF because alarm_id -> alarms(group_id, user_id).
CREATE TABLE alarm_instances (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    alarm_id             UUID        NOT NULL REFERENCES alarms(id) ON DELETE CASCADE,
    scheduled_for        TIMESTAMPTZ NOT NULL,
    status               VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED',
    ring_started_at      TIMESTAMPTZ NULL,
    oversleep_started_at TIMESTAMPTZ NULL,
    last_activity_at     TIMESTAMPTZ NULL,
    woken_up_at          TIMESTAMPTZ NULL,
    version              INTEGER     NOT NULL DEFAULT 0,

    CONSTRAINT uq_alarm_instances_schedule
        UNIQUE (alarm_id, scheduled_for),
    CONSTRAINT chk_alarm_instances_status
        CHECK (status IN (
            'SCHEDULED',
            'RINGING',
            'OVERSLEEPING',
            'CRITICAL_OVERSLEEP',
            'SOLVING',
            'AWAKE'
        )),
    CONSTRAINT chk_alarm_instances_awake_timestamp
        CHECK ((status = 'AWAKE') = (woken_up_at IS NOT NULL)),
    CONSTRAINT chk_alarm_instances_woken_after_schedule
        CHECK (woken_up_at IS NULL OR woken_up_at >= scheduled_for),
    CONSTRAINT chk_alarm_instances_version
        CHECK (version >= 0)
);

-- 7. Custom Sounds (metadata only; audio files live in MinIO / S3)
CREATE TABLE custom_sounds (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id        UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    title           VARCHAR(80)  NOT NULL,
    object_key      VARCHAR(255) NOT NULL UNIQUE,
    mime_type       VARCHAR(50)  NOT NULL,
    duration_sec    SMALLINT     NOT NULL,
    file_size_bytes INTEGER      NOT NULL,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_custom_sounds_mime
        CHECK (mime_type IN ('audio/mpeg', 'audio/wav', 'audio/ogg')),
    CONSTRAINT chk_custom_sounds_duration
        CHECK (duration_sec > 0 AND duration_sec <= 10),
    CONSTRAINT chk_custom_sounds_size
        CHECK (file_size_bytes > 0 AND file_size_bytes <= 2097152)
);

-- 8. Nudges (logs both custom audio nudges and >5-minute call escalations)
CREATE TABLE nudges (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    alarm_instance_id UUID        NOT NULL REFERENCES alarm_instances(id) ON DELETE CASCADE,
    sender_id         UUID        NOT NULL REFERENCES users(id)           ON DELETE CASCADE,
    nudge_type        VARCHAR(10) NOT NULL,
    sound_id          UUID        NULL     REFERENCES custom_sounds(id)   ON DELETE RESTRICT,
    sent_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_nudges_type
        CHECK (nudge_type IN ('AUDIO', 'CALL')),
    CONSTRAINT chk_nudges_sound_pairing
        CHECK (
            (nudge_type = 'AUDIO' AND sound_id IS NOT NULL) OR
            (nudge_type = 'CALL'  AND sound_id IS NULL)
        )
);

-- 9. Challenge Attempts (wake-up puzzle attempts per alarm instance)
CREATE TABLE challenge_attempts (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    alarm_instance_id UUID        NOT NULL REFERENCES alarm_instances(id) ON DELETE CASCADE,
    challenge_type    VARCHAR(20) NOT NULL,
    payload_json      JSONB       NOT NULL,
    status            VARCHAR(15) NOT NULL DEFAULT 'ACTIVE',
    started_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at      TIMESTAMPTZ NULL,

    CONSTRAINT chk_challenge_attempts_type
        CHECK (challenge_type IN ('QUICK_MATH', 'MINI_SUDOKU', 'MEMORY_SEQUENCE')),
    CONSTRAINT chk_challenge_attempts_status
        CHECK (status IN ('ACTIVE', 'SOLVED', 'TIMED_OUT')),
    CONSTRAINT chk_challenge_attempts_completed
        CHECK ((status = 'ACTIVE') = (completed_at IS NULL)),
    CONSTRAINT chk_challenge_attempts_time_order
        CHECK (completed_at IS NULL OR completed_at >= started_at)
);

-- 10. Group Challenge Votes (Phase 2: night-before vote for tomorrow's puzzle)
CREATE TABLE group_challenge_votes (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    group_id       UUID        NOT NULL,
    user_id        UUID        NOT NULL,
    target_date    DATE        NOT NULL,
    challenge_type VARCHAR(20) NOT NULL,
    voted_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT fk_votes_membership
        FOREIGN KEY (group_id, user_id)
        REFERENCES group_members(group_id, user_id)
        ON DELETE CASCADE,
    CONSTRAINT uq_votes_one_per_day
        UNIQUE (group_id, user_id, target_date),
    CONSTRAINT chk_votes_challenge_type
        CHECK (challenge_type IN ('QUICK_MATH', 'MINI_SUDOKU', 'MEMORY_SEQUENCE'))
);

-- ============================================================================
-- Indexes
-- ============================================================================

-- Fast lookup of all groups a user belongs to
CREATE INDEX idx_group_members_user_id
    ON group_members (user_id);

-- Fast lookup of enabled alarms in a group
CREATE INDEX idx_alarms_group_enabled
    ON alarms (group_id)
    WHERE enabled = TRUE;

-- Scheduler: find due alarms ready to transition SCHEDULED -> RINGING
CREATE INDEX idx_alarm_instances_due
    ON alarm_instances (scheduled_for)
    WHERE status = 'SCHEDULED';

-- Scheduler: find RINGING alarms whose grace period expired
CREATE INDEX idx_alarm_instances_ringing
    ON alarm_instances (ring_started_at)
    WHERE status = 'RINGING';

-- Scheduler: find SOLVING alarms idle for > 2 minutes
CREATE INDEX idx_alarm_instances_solving_idle
    ON alarm_instances (last_activity_at)
    WHERE status = 'SOLVING';

-- Scheduler: find OVERSLEEPING alarms past 5 minutes for call escalation
CREATE INDEX idx_alarm_instances_oversleep
    ON alarm_instances (oversleep_started_at)
    WHERE status = 'OVERSLEEPING';

-- Enforce at most one ACTIVE puzzle attempt per alarm instance
CREATE UNIQUE INDEX uq_challenge_attempts_one_active
    ON challenge_attempts (alarm_instance_id)
    WHERE status = 'ACTIVE';

-- Fast lookup of nudges for an alarm instance or by sender
CREATE INDEX idx_nudges_instance_sent
    ON nudges (alarm_instance_id, sent_at DESC);

CREATE INDEX idx_nudges_sender
    ON nudges (sender_id);

-- Fast lookup of active sounds owned by a user
CREATE INDEX idx_custom_sounds_owner_active
    ON custom_sounds (owner_id)
    WHERE is_active = TRUE;

-- ============================================================================
-- Views
-- ============================================================================

-- Live group status view (explicitly excludes phone_number for privacy)
CREATE VIEW v_group_live_status AS
SELECT
    gm.group_id,
    u.id            AS user_id,
    u.username,
    a.id            AS alarm_id,
    ai.id           AS alarm_instance_id,
    ai.scheduled_for,
    ai.status,
    ai.oversleep_started_at,
    ai.woken_up_at,
    u.allow_emergency_calls
FROM group_members gm
JOIN users u
    ON u.id = gm.user_id
LEFT JOIN alarms a
    ON a.group_id = gm.group_id
   AND a.user_id  = gm.user_id
   AND a.enabled  = TRUE
LEFT JOIN LATERAL (
    SELECT *
    FROM alarm_instances i
    WHERE i.alarm_id = a.id
    ORDER BY i.scheduled_for DESC
    LIMIT 1
) ai ON TRUE;

-- Group wake-up statistics (average delay after scheduled time and nudges received)
CREATE VIEW v_group_wakeup_stats AS
SELECT
    a.group_id,
    a.user_id,
    u.username,
    COUNT(ai.id) FILTER (WHERE ai.status = 'AWAKE') AS total_wakeups,
    ROUND(
        AVG(EXTRACT(EPOCH FROM (ai.woken_up_at - ai.scheduled_for)))
        FILTER (WHERE ai.status = 'AWAKE'),
        1
    ) AS avg_wakeup_delay_sec,
    COUNT(n.id) AS total_nudges_received
FROM alarms a
JOIN users u
    ON u.id = a.user_id
LEFT JOIN alarm_instances ai
    ON ai.alarm_id = a.id
LEFT JOIN nudges n
    ON n.alarm_instance_id = ai.id
GROUP BY a.group_id, a.user_id, u.username;
