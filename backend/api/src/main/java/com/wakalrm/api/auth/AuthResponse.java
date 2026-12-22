package com.wakalrm.api.auth;

public record AuthResponse(
        String accessToken,
        String tokenType,
        UserProfileResponse user
) {

    public static AuthResponse bearer(String token, UserEntity user) {
        return new AuthResponse(token, "Bearer", UserProfileResponse.from(user));
    }
}
