package com.wakalrm.api.security;

import java.util.UUID;

public record AuthenticatedUser(UUID userId, String username, String email) {
}
