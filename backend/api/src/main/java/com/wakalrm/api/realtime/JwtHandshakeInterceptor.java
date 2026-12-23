package com.wakalrm.api.realtime;

import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/**
 * Captures an optional JWT bearer token from the HTTP WebSocket upgrade request
 * (either {@code Authorization: Bearer <token>} header or {@code ?token=<token>} query parameter)
 * so STOMP {@code CONNECT} can authenticate clients regardless of transport constraints.
 */
@Component
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    public static final String JWT_TOKEN_ATTR = "wakalrm.jwtToken";

    @Override
    public boolean beforeHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Map<String, Object> attributes
    ) {
        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            attributes.put(JWT_TOKEN_ATTR, authHeader.substring(7).trim());
            return true;
        }

        String queryToken = UriComponentsBuilder.fromUri(request.getURI())
                .build()
                .getQueryParams()
                .getFirst("token");
        if (queryToken != null && !queryToken.isBlank()) {
            attributes.put(JWT_TOKEN_ATTR, queryToken.trim());
        }
        return true;
    }

    @Override
    public void afterHandshake(
            ServerHttpRequest request,
            ServerHttpResponse response,
            WebSocketHandler wsHandler,
            Exception exception
    ) {
        // No post-handshake action needed
    }
}
