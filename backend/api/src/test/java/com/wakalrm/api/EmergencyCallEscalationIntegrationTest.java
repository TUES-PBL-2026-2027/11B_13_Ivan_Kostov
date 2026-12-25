package com.wakalrm.api;

import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.challenge.ChallengeType;
import com.wakalrm.core.realtime.GroupEventMessage;
import com.wakalrm.core.realtime.GroupEventType;
import com.wakalrm.core.realtime.RealtimeChannels;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "wakalrm.realtime.redis-enabled=true",
                "wakalrm.demo.enabled=true"
        }
)
@ActiveProfiles("test")
@Testcontainers
class EmergencyCallEscalationIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate redisTemplate;

    // JdkClientHttpRequestFactory natively supports HTTP PATCH
    private final RestTemplate restTemplate = new RestTemplate(new JdkClientHttpRequestFactory());

    @BeforeEach
    void cleanState() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE group_challenge_votes,
                               challenge_attempts,
                               nudges,
                               custom_sounds,
                               alarm_instances,
                               alarm_days,
                               alarms,
                               group_members,
                               groups,
                               users
                CASCADE
                """);
        var keys = redisTemplate.keys("wakalrm:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    @Test
    void profileOptInValidationEnforcesE164AndPhoneRequirement() {
        String aliceToken = registerUser("alice@priv.dev", "alice", null, false);

        // Opting in without a phone number -> 400 Bad Request
        HttpClientErrorException missingPhone = assertThrows(HttpClientErrorException.class, () ->
                patchJson("/api/auth/me", aliceToken, Map.of("allowEmergencyCalls", true))
        );
        assertEquals(HttpStatus.BAD_REQUEST, missingPhone.getStatusCode());

        // Invalid non-E.164 phone number -> 400 Bad Request
        HttpClientErrorException badPhone = assertThrows(HttpClientErrorException.class, () ->
                patchJson("/api/auth/me", aliceToken, Map.of(
                        "phoneNumber", "0888-123-456",
                        "allowEmergencyCalls", true
                ))
        );
        assertEquals(HttpStatus.BAD_REQUEST, badPhone.getStatusCode());

        // Valid E.164 opt-in -> 200 OK
        JsonNode optedIn = patchJson("/api/auth/me", aliceToken, Map.of(
                "phoneNumber", "+359888123456",
                "allowEmergencyCalls", true
        ));
        assertEquals("+359888123456", optedIn.get("phoneNumber").asString());
        assertTrue(optedIn.get("allowEmergencyCalls").asBoolean());

        // Opting out while keeping phone -> 200 OK
        JsonNode optedOut = patchJson("/api/auth/me", aliceToken, Map.of("allowEmergencyCalls", false));
        assertEquals("+359888123456", optedOut.get("phoneNumber").asString());
        assertFalse(optedOut.get("allowEmergencyCalls").asBoolean());
    }

    @Test
    void emergencyCallEscalationEnforcesPrivacyAwakeCallerAndCriticalOversleep() throws Exception {
        String alicePhone = "+359888555444";
        String aliceToken = registerUser("alice@call.dev", "alice", null, false);
        String bobToken = registerUser("bob@call.dev", "bob", null, false);
        String eveToken = registerUser("eve@call.dev", "eve", null, false);

        // Alice creates group, Bob joins
        JsonNode group = postJson("/api/groups", aliceToken, Map.of("name", "Critical Squad"));
        UUID groupId = UUID.fromString(group.get("id").asString());
        postJson("/api/groups/join", bobToken, Map.of("inviteCode", group.get("inviteCode").asString()));

        // Alice opts in via PATCH /api/auth/me
        patchJson("/api/auth/me", aliceToken, Map.of(
                "phoneNumber", alicePhone,
                "allowEmergencyCalls", true
        ));

        // Both Alice and Bob create alarms in the group
        JsonNode aliceAlarm = postJson("/api/alarms", aliceToken, Map.of(
                "groupId", groupId.toString(),
                "label", "Alice 7AM",
                "targetTime", "07:00:00",
                "timezone", "Europe/Sofia",
                "isRecurring", true,
                "daysOfWeek", List.of(1, 2, 3, 4, 5)
        ));
        UUID aliceAlarmId = UUID.fromString(aliceAlarm.get("id").asString());

        JsonNode bobAlarm = postJson("/api/alarms", bobToken, Map.of(
                "groupId", groupId.toString(),
                "label", "Bob 6:45AM",
                "targetTime", "06:45:00",
                "timezone", "Europe/Sofia",
                "isRecurring", true,
                "daysOfWeek", List.of(1, 2, 3, 4, 5)
        ));
        UUID bobAlarmId = UUID.fromString(bobAlarm.get("id").asString());

        // Trigger Alice's alarm -> RINGING -> move to OVERSLEEPING (<5 min)
        JsonNode aliceTrigger = postJson("/api/demo/trigger-now/" + aliceAlarmId + "?immediate=true", aliceToken, null);
        UUID aliceInstanceId = UUID.fromString(aliceTrigger.get("alarmInstanceId").asString());
        jdbcTemplate.update(
                "UPDATE alarm_instances SET status = 'OVERSLEEPING', oversleep_started_at = NOW() WHERE id = ?",
                aliceInstanceId
        );

        // 1. Verify /board NEVER leaks phone_number even though Alice opted in
        String rawBoard = getRaw("/api/groups/" + groupId + "/board", bobToken);
        assertFalse(rawBoard.contains(alicePhone), "/board must never leak phone_number");
        assertFalse(rawBoard.contains("phoneNumber"), "/board DTO must not contain phoneNumber key");

        // 2. Move Alice to CRITICAL_OVERSLEEP (>5 min)
        jdbcTemplate.update(
                "UPDATE alarm_instances SET status = 'CRITICAL_OVERSLEEP', oversleep_started_at = NOW() - INTERVAL '6 minutes' WHERE id = ?",
                aliceInstanceId
        );
        // Confirm /board STILL never leaks phone_number even in CRITICAL_OVERSLEEP
        String rawCriticalBoard = getRaw("/api/groups/" + groupId + "/board", bobToken);
        assertFalse(rawCriticalBoard.contains(alicePhone), "/board must never leak phone_number in CRITICAL_OVERSLEEP");

        // 3. Sleeping caller (Bob has not woken up today) is DENIED (409 Conflict)
        HttpClientErrorException sleepingCaller = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + aliceInstanceId + "/call-escalation", bobToken, null)
        );
        assertEquals(HttpStatus.CONFLICT, sleepingCaller.getStatusCode());
        assertTrue(sleepingCaller.getResponseBodyAsString().toLowerCase().contains("awake"));

        // 4. Outsider Eve is DENIED (403 Forbidden)
        HttpClientErrorException outsiderDenied = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + aliceInstanceId + "/call-escalation", eveToken, null)
        );
        assertEquals(HttpStatus.FORBIDDEN, outsiderDenied.getStatusCode());

        // 5. Bob wakes up by solving his own wake-up puzzle -> Bob is now AWAKE!
        JsonNode bobTrigger = postJson("/api/demo/trigger-now/" + bobAlarmId + "?immediate=true", bobToken, null);
        UUID bobInstanceId = UUID.fromString(bobTrigger.get("alarmInstanceId").asString());
        JsonNode bobStart = postJson(
                "/api/instances/" + bobInstanceId + "/start-solving",
                bobToken,
                Map.of("challengeType", ChallengeType.MEMORY_SEQUENCE.name())
        );
        List<String> seq = new ArrayList<>();
        for (JsonNode item : bobStart.get("payload").get("sequence")) {
            seq.add(item.asString());
        }
        JsonNode bobSolved = postJson(
                "/api/instances/" + bobInstanceId + "/submit-answer",
                bobToken,
                Map.of("sequence", seq)
        );
        assertEquals("AWAKE", bobSolved.get("status").asString());

        // 6. If Alice temporarily opts out, awake Bob is DENIED (409 Conflict)
        patchJson("/api/auth/me", aliceToken, Map.of("allowEmergencyCalls", false));
        HttpClientErrorException optOutDenied = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + aliceInstanceId + "/call-escalation", bobToken, null)
        );
        assertEquals(HttpStatus.CONFLICT, optOutDenied.getStatusCode());

        // Re-enable Alice's opt-in
        patchJson("/api/auth/me", aliceToken, Map.of("allowEmergencyCalls", true));

        // 7. If Alice is only OVERSLEEPING (<5 min), awake Bob is STILL DENIED (409 Conflict)
        jdbcTemplate.update(
                "UPDATE alarm_instances SET status = 'OVERSLEEPING' WHERE id = ?",
                aliceInstanceId
        );
        HttpClientErrorException notCriticalDenied = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + aliceInstanceId + "/call-escalation", bobToken, null)
        );
        assertEquals(HttpStatus.CONFLICT, notCriticalDenied.getStatusCode());

        // Back to CRITICAL_OVERSLEEP
        jdbcTemplate.update(
                "UPDATE alarm_instances SET status = 'CRITICAL_OVERSLEEP' WHERE id = ?",
                aliceInstanceId
        );

        // 8. Connect WebSocket subscriber to confirm EMERGENCY_CALL_ESCALATED event leaks NO phone_number
        WebSocketStompClient stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());
        BlockingQueue<GroupEventMessage> wsEvents = new LinkedBlockingQueue<>();

        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + aliceToken);
        StompSession session = stompClient.connectAsync(
                wsUrl(),
                new WebSocketHttpHeaders(),
                connectHeaders,
                new StompSessionHandlerAdapter() {}
        ).get(5, TimeUnit.SECONDS);

        session.subscribe(RealtimeChannels.groupTopic(groupId), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return GroupEventMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                wsEvents.add((GroupEventMessage) payload);
            }
        });
        Thread.sleep(250);

        // 9. Awake Bob calls CRITICAL_OVERSLEEP opted-in Alice -> 200 OK with phoneNumber + tel: URI!
        JsonNode callRes = postJson("/api/instances/" + aliceInstanceId + "/call-escalation", bobToken, null);
        assertEquals(alicePhone, callRes.get("phoneNumber").asString());
        assertEquals("tel:" + alicePhone, callRes.get("dialUri").asString());
        assertEquals("alice", callRes.get("targetUsername").asString());
        assertEquals("bob", callRes.get("callerUsername").asString());
        assertNotNull(callRes.get("nudgeId").asString());

        // Verify CALL row logged in PostgreSQL nudges table with sound_id IS NULL
        Map<String, Object> nudgeRow = jdbcTemplate.queryForMap(
                "SELECT nudge_type, sound_id FROM nudges WHERE alarm_instance_id = ? ORDER BY sent_at DESC LIMIT 1",
                aliceInstanceId
        );
        assertEquals("CALL", nudgeRow.get("nudge_type"));
        assertNull(nudgeRow.get("sound_id"));

        // Verify history endpoint shows CALL nudge
        JsonNode history = getJson("/api/instances/" + aliceInstanceId + "/nudges", bobToken);
        assertEquals(1, history.size());
        assertEquals("CALL", history.get(0).get("nudgeType").asString());
        assertEquals("bob", history.get(0).get("senderUsername").asString());

        // Verify WebSocket broadcast arrived and NEVER leaked phoneNumber
        GroupEventMessage wsCallEvent = wsEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(wsCallEvent);
        assertEquals(GroupEventType.EMERGENCY_CALL_ESCALATED, wsCallEvent.eventType());
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, wsCallEvent.status());
        assertNotNull(wsCallEvent.callEscalation());
        assertEquals("bob", wsCallEvent.callEscalation().callerUsername());
        assertFalse(objectMapper.writeValueAsString(wsCallEvent).contains(alicePhone),
                "WebSocket EMERGENCY_CALL_ESCALATED must never leak phone_number");

        session.disconnect();
        stompClient.stop();
    }

    private String registerUser(String email, String username, String phone, boolean allowCalls) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("username", username);
        body.put("password", "Password123!");
        if (phone != null) {
            body.put("phoneNumber", phone);
        }
        body.put("allowEmergencyCalls", allowCalls);
        JsonNode response = postJson("/api/auth/register", null, body);
        return response.get("accessToken").asString();
    }

    private String getRaw(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        if (token != null) {
            headers.setBearerAuth(token);
        }
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + path,
                HttpMethod.GET,
                new HttpEntity<>(headers),
                String.class
        );
        return response.getBody();
    }

    private JsonNode getJson(String path, String token) {
        return objectMapper.readTree(getRaw(path, token));
    }

    private JsonNode postJson(String path, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        String payload = body != null ? objectMapper.writeValueAsString(body) : "";
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + path,
                HttpMethod.POST,
                new HttpEntity<>(payload, headers),
                String.class
        );
        return objectMapper.readTree(response.getBody());
    }

    private JsonNode patchJson(String path, String token, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (token != null) {
            headers.setBearerAuth(token);
        }
        String payload = body != null ? objectMapper.writeValueAsString(body) : "";
        ResponseEntity<String> response = restTemplate.exchange(
                baseUrl() + path,
                HttpMethod.PATCH,
                new HttpEntity<>(payload, headers),
                String.class
        );
        return objectMapper.readTree(response.getBody());
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private String wsUrl() {
        return "ws://localhost:" + port + "/ws";
    }
}
