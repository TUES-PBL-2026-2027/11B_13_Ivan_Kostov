package com.wakalrm.api.groups;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JoinGroupRequest(
        @NotBlank(message = "Invite code is required")
        @Size(min = 4, max = 16, message = "Invite code must be between 4 and 16 characters")
        String inviteCode
) {
}
