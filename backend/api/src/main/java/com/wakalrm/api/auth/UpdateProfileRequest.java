package com.wakalrm.api.auth;

import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @Size(max = 20, message = "Phone number must be at most 20 characters")
        String phoneNumber,

        Boolean allowEmergencyCalls
) {
}
