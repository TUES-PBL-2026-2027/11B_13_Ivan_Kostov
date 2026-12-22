package com.wakalrm.api.groups;

import com.wakalrm.core.alarm.AlarmStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Reads the PostgreSQL v_group_live_status view directly.
 * The SQL view itself excludes phone_number so phone numbers are never fetched for board responses.
 */
@Repository
public class GroupBoardQueryRepository {

    private static final String LIVE_BOARD_SQL = """
            SELECT user_id,
                   username,
                   alarm_id,
                   alarm_instance_id,
                   scheduled_for,
                   status,
                   oversleep_started_at,
                   woken_up_at,
                   allow_emergency_calls
            FROM v_group_live_status
            WHERE group_id = ?
            ORDER BY username ASC, scheduled_for DESC NULLS LAST
            """;

    private final JdbcTemplate jdbcTemplate;

    public GroupBoardQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<GroupBoardEntryResponse> findLiveBoardByGroupId(UUID groupId) {
        return jdbcTemplate.query(LIVE_BOARD_SQL, (rs, rowNum) -> {
            String rawStatus = rs.getString("status");
            AlarmStatus status = rawStatus != null ? AlarmStatus.valueOf(rawStatus) : null;
            return new GroupBoardEntryResponse(
                    rs.getObject("user_id", UUID.class),
                    rs.getString("username"),
                    rs.getObject("alarm_id", UUID.class),
                    rs.getObject("alarm_instance_id", UUID.class),
                    toInstant(rs.getTimestamp("scheduled_for")),
                    status,
                    toInstant(rs.getTimestamp("oversleep_started_at")),
                    toInstant(rs.getTimestamp("woken_up_at")),
                    rs.getBoolean("allow_emergency_calls")
            );
        }, groupId);
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }
}
