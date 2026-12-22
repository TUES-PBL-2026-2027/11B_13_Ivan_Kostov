package com.wakalrm.api.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * Authenticated user's own profile (returned ONLY on /api/auth/* endpoints, never in group DTOs).
 */
public record UserProfileResponse(
        UUID id,
        String email,
        String username,
        String phoneNumber,
        boolean allowEmergencyCalls,
        Instant createdAt
) {

    public static UserProfileResponse from(UserEntity user) {
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getUsername(),
                user.getPhoneNumber(),
                user.isAllowEmergencyCalls(),
                user.getCreatedAt()
        );
    }
}
