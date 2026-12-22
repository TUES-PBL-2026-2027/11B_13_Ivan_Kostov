package com.wakalrm.api.groups;

import java.time.Instant;
import java.util.UUID;

public record GroupSummaryResponse(
        UUID id,
        String name,
        String inviteCode,
        GroupRole role,
        long memberCount,
        Instant createdAt
) {
}
