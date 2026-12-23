package com.wakalrm.api.realtime;

import com.wakalrm.api.groups.GroupMemberRepository;
import com.wakalrm.api.security.AuthenticatedUser;
import com.wakalrm.api.security.JwtService;
import com.wakalrm.core.realtime.RealtimeChannels;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enforces JWT authentication on STOMP {@code CONNECT} and group membership
 * authorization on {@code SUBSCRIBE} to {@code /topic/groups/{groupId}}.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private final JwtService jwtService;
    private final GroupMemberRepository groupMemberRepository;

    public StompAuthChannelInterceptor(
            JwtService jwtService,
            GroupMemberRepository groupMemberRepository
    ) {
        this.jwtService = jwtService;
        this.groupMemberRepository = groupMemberRepository;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String token = extractToken(accessor);
            if (token == null || token.isBlank()) {
                throw new AccessDeniedException("Authentication required for WebSocket connection");
            }
            AuthenticatedUser user = jwtService.parseToken(token)
                    .orElseThrow(() -> new AccessDeniedException("Invalid or expired JWT token"));

            UsernamePasswordAuthenticationToken auth =
                    new UsernamePasswordAuthenticationToken(user, null, List.of());
            accessor.setUser(auth);
        } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
            authorizeSubscription(accessor);
        }

        return message;
    }

    private void authorizeSubscription(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(RealtimeChannels.GROUP_TOPIC_PREFIX)) {
            return;
        }

        AuthenticatedUser user = extractAuthenticatedUser(accessor.getUser());
        if (user == null) {
            throw new AccessDeniedException("Authentication required to subscribe to group topics");
        }

        String rawGroupId = destination.substring(RealtimeChannels.GROUP_TOPIC_PREFIX.length());
        int slashIdx = rawGroupId.indexOf('/');
        if (slashIdx >= 0) {
            rawGroupId = rawGroupId.substring(0, slashIdx);
        }

        UUID groupId;
        try {
            groupId = UUID.fromString(rawGroupId);
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException("Invalid group topic destination");
        }

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(groupId, user.userId())) {
            throw new AccessDeniedException("You must be a member of the group to subscribe to its live status");
        }
    }

    private static String extractToken(StompHeaderAccessor accessor) {
        String authHeader = accessor.getFirstNativeHeader("Authorization");
        if (authHeader == null) {
            authHeader = accessor.getFirstNativeHeader("authorization");
        }
        if (authHeader != null) {
            if (authHeader.startsWith("Bearer ")) {
                return authHeader.substring(7).trim();
            }
            return authHeader.trim();
        }

        Map<String, Object> sessionAttrs = accessor.getSessionAttributes();
        if (sessionAttrs != null) {
            Object handshakeToken = sessionAttrs.get(JwtHandshakeInterceptor.JWT_TOKEN_ATTR);
            if (handshakeToken instanceof String token) {
                return token;
            }
        }
        return null;
    }

    private static AuthenticatedUser extractAuthenticatedUser(Principal principal) {
        if (principal instanceof UsernamePasswordAuthenticationToken auth
                && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }
}
