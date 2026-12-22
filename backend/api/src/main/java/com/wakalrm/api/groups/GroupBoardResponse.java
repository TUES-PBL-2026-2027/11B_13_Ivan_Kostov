package com.wakalrm.api.groups;

import java.util.List;
import java.util.UUID;

public record GroupBoardResponse(
        UUID groupId,
        String groupName,
        String inviteCode,
        List<GroupBoardEntryResponse> entries
) {
}
