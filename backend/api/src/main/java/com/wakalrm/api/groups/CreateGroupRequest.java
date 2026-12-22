package com.wakalrm.api.groups;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateGroupRequest(
        @NotBlank(message = "Group name is required")
        @Size(min = 2, max = 100, message = "Group name must be between 2 and 100 characters")
        String name
) {
}
