package com.wakalrm.api;

import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.challenge.ChallengeType;
import com.wakalrm.core.challenge.QuickMathQuestion;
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
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
class RealtimeAndPuzzleIntegrationTest {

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

    private final RestTemplate restTemplate = new RestTemplate();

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
        redisTemplate.delete(RealtimeChannels.REDIS_TIMING_POLICY_KEY);
    }

    @Test
    void demoTimersPersistInRedisAndCanBeCustomizedOrReset() {
        String aliceToken = registerUser("alice@demo.dev", "alice", "+359888111222", true);

        // Default timers initially (60s / 120s / 300s)
        JsonNode initial = getJson("/api/demo/timers", aliceToken);
        assertEquals(60, initial.get("gracePeriodSeconds").asLong());
        assertEquals(120, initial.get("idleTimeoutSeconds").asLong());
        assertEquals(300, initial.get("criticalOversleepSeconds").asLong());
        assertFalse(initial.get("demoMode").asBoolean());

        // Empty POST applies Demo preset (5s / 10s / 20s) and writes to Redis
        JsonNode demoPreset = postJson("/api/demo/timers", aliceToken, Map.of());
        assertEquals(5, demoPreset.get("gracePeriodSeconds").asLong());
        assertEquals(10, demoPreset.get("idleTimeoutSeconds").asLong());
        assertEquals(20, demoPreset.get("criticalOversleepSeconds").asLong());
        assertTrue(demoPreset.get("demoMode").asBoolean());
        assertNotNull(redisTemplate.opsForValue().get(RealtimeChannels.REDIS_TIMING_POLICY_KEY));

        // Partial override updates only specified fields
        JsonNode custom = postJson("/api/demo/timers", aliceToken, Map.of("idleTimeoutSeconds", 7));
        assertEquals(5, custom.get("gracePeriodSeconds").asLong());
        assertEquals(7, custom.get("idleTimeoutSeconds").asLong());
        assertEquals(20, custom.get("criticalOversleepSeconds").asLong());

        // Reset restores defaults and clears Redis key
        JsonNode reset = postJson("/api/demo/timers", aliceToken, Map.of("resetToDefaults", true));
        assertEquals(60, reset.get("gracePeriodSeconds").asLong());
        assertFalse(reset.get("demoMode").asBoolean());
    }

    @Test
    void websocketStompAuthAndRedisPubSubFanOutWithFullPuzzleLifecycle() throws Exception {
        String alicePhone = "+359888999000";
        String aliceToken = registerUser("alice@ws.dev", "alice", alicePhone, true);
        String bobToken = registerUser("bob@ws.dev", "bob", null, false);
        String outsiderToken = registerUser("eve@ws.dev", "eve", null, false);

        // Alice creates group, Bob joins
        JsonNode group = postJson("/api/groups", aliceToken, Map.of("name", "Early Squad"));
        UUID groupId = UUID.fromString(group.get("id").asString());
        String inviteCode = group.get("inviteCode").asString();
        postJson("/api/groups/join", bobToken, Map.of("inviteCode", inviteCode));

        // Alice creates an alarm
        JsonNode alarm = postJson("/api/alarms", aliceToken, Map.of(
                "groupId", groupId.toString(),
                "label", "Demo Alarm",
                "targetTime", "07:00:00",
                "timezone", "Europe/Sofia",
                "isRecurring", true,
                "daysOfWeek", List.of(1, 2, 3, 4, 5)
        ));
        UUID alarmId = UUID.fromString(alarm.get("id").asString());

        WebSocketStompClient stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());

        // 1. Unauthenticated STOMP CONNECT must fail
        assertThrows(ExecutionException.class, () -> stompClient.connectAsync(
                wsUrl(),
                new WebSocketHttpHeaders(),
                new StompHeaders(),
                new StompSessionHandlerAdapter() {}
        ).get(5, TimeUnit.SECONDS));

        // 1b. Authenticated outsider cannot subscribe to a group they do not belong to
        BlockingQueue<GroupEventMessage> outsiderEvents = new LinkedBlockingQueue<>();
        BlockingQueue<String> outsiderErrors = new LinkedBlockingQueue<>();
        StompHeaders outsiderConnectHeaders = new StompHeaders();
        outsiderConnectHeaders.add("Authorization", "Bearer " + outsiderToken);
        StompSession outsiderSession = stompClient.connectAsync(
                wsUrl(),
                new WebSocketHttpHeaders(),
                outsiderConnectHeaders,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleException(StompSession session, org.springframework.messaging.simp.stomp.StompCommand command,
                                                StompHeaders headers, byte[] payload, Throwable exception) {
                        outsiderErrors.add(exception.getMessage() != null ? exception.getMessage() : exception.toString());
                    }

                    @Override
                    public void handleTransportError(StompSession session, Throwable exception) {
                        outsiderErrors.add(exception.getMessage() != null ? exception.getMessage() : exception.toString());
                    }
                }
        ).get(5, TimeUnit.SECONDS);
        outsiderSession.subscribe(RealtimeChannels.groupTopic(groupId), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return GroupEventMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                outsiderEvents.add((GroupEventMessage) payload);
            }
        });
        assertNotNull(outsiderErrors.poll(5, TimeUnit.SECONDS),
                "Outsider subscription to another group's topic must trigger a STOMP/transport error");

        // 2. Bob connects with JWT and subscribes to /topic/groups/{groupId}
        BlockingQueue<GroupEventMessage> bobEvents = new LinkedBlockingQueue<>();
        StompHeaders bobConnectHeaders = new StompHeaders();
        bobConnectHeaders.add("Authorization", "Bearer " + bobToken);

        StompSession bobSession = stompClient.connectAsync(
                wsUrl(),
                new WebSocketHttpHeaders(),
                bobConnectHeaders,
                new StompSessionHandlerAdapter() {}
        ).get(5, TimeUnit.SECONDS);

        bobSession.subscribe(RealtimeChannels.groupTopic(groupId), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return GroupEventMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                bobEvents.add((GroupEventMessage) payload);
            }
        });
        Thread.sleep(250);

        // 3. Outsider cannot trigger Alice's alarm (403)
        HttpClientErrorException forbiddenTrigger = assertThrows(
                HttpClientErrorException.class,
                () -> postJson("/api/demo/trigger-now/" + alarmId + "?immediate=true", outsiderToken, null)
        );
        assertEquals(HttpStatus.FORBIDDEN, forbiddenTrigger.getStatusCode());

        // 4. Alice triggers alarm immediately -> Bob receives ALARM_TRIGGERED (RINGING) via Redis Pub/Sub -> STOMP
        JsonNode triggerRes = postJson("/api/demo/trigger-now/" + alarmId + "?immediate=true", aliceToken, null);
        UUID instanceId = UUID.fromString(triggerRes.get("alarmInstanceId").asString());
        assertEquals("RINGING", triggerRes.get("status").asString());

        GroupEventMessage ringingEvent = bobEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(ringingEvent, "Bob should receive RINGING event over WebSocket");
        assertEquals(GroupEventType.ALARM_TRIGGERED, ringingEvent.eventType());
        assertEquals(AlarmStatus.RINGING, ringingEvent.status());
        assertEquals("alice", ringingEvent.username());

        // Verify Redis Pub/Sub bridge also fans out scheduler-published events (simulated USER_OVERSLEPT from scheduler)
        GroupEventMessage simulatedSchedulerEvent = new GroupEventMessage(
                GroupEventType.USER_OVERSLEPT,
                groupId,
                instanceId,
                alarmId,
                ringingEvent.userId(),
                "alice",
                AlarmStatus.OVERSLEEPING,
                ringingEvent.scheduledFor(),
                ringingEvent.ringStartedAt(),
                Instant.now(),
                null,
                null,
                Instant.now()
        );
        redisTemplate.convertAndSend(
                RealtimeChannels.REDIS_GROUP_EVENTS_CHANNEL,
                objectMapper.writeValueAsString(simulatedSchedulerEvent)
        );
        GroupEventMessage oversleptEvent = bobEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(oversleptEvent, "Bob should receive scheduler event fanned out via Redis Pub/Sub");
        assertEquals(GroupEventType.USER_OVERSLEPT, oversleptEvent.eventType());
        assertEquals(AlarmStatus.OVERSLEEPING, oversleptEvent.status());
        assertFalse(objectMapper.writeValueAsString(oversleptEvent).contains(alicePhone));

        // 5. Bob cannot start solving Alice's alarm (403)
        HttpClientErrorException forbiddenSolve = assertThrows(
                HttpClientErrorException.class,
                () -> postJson("/api/instances/" + instanceId + "/start-solving", bobToken, Map.of())
        );
        assertEquals(HttpStatus.FORBIDDEN, forbiddenSolve.getStatusCode());

        // 6. Alice starts solving QUICK_MATH -> Bob receives SOLVING_STARTED (SOLVING)
        JsonNode solvingRes = postJson(
                "/api/instances/" + instanceId + "/start-solving",
                aliceToken,
                Map.of("challengeType", "QUICK_MATH")
        );
        assertEquals("SOLVING", solvingRes.get("status").asString());
        assertEquals("QUICK_MATH", solvingRes.get("challengeType").asString());

        GroupEventMessage solvingEvent = bobEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(solvingEvent);
        assertEquals(GroupEventType.SOLVING_STARTED, solvingEvent.eventType());
        assertEquals(AlarmStatus.SOLVING, solvingEvent.status());

        // 7. Alice sends heartbeat while SOLVING -> 200 OK
        JsonNode hbRes = postJson("/api/instances/" + instanceId + "/heartbeat", aliceToken, null);
        assertEquals("SOLVING", hbRes.get("status").asString());
        assertNotNull(hbRes.get("lastActivityAt").asString());

        // 8. Alice submits wrong answer -> stays SOLVING with solved=false
        JsonNode wrongRes = postJson(
                "/api/instances/" + instanceId + "/submit-answer",
                aliceToken,
                Map.of("answers", List.of(-99999, -99999, -99999))
        );
        assertFalse(wrongRes.get("solved").asBoolean());
        assertEquals("SOLVING", wrongRes.get("status").asString());

        // 9. Alice computes the real QuickMath answers and submits -> transitions to AWAKE & Bob receives USER_WOKE_UP
        List<Integer> expectedAnswers = new ArrayList<>();
        for (JsonNode q : solvingRes.get("payload").get("questions")) {
            QuickMathQuestion question = new QuickMathQuestion(
                    q.get("left").asInt(),
                    q.get("operator").asString(),
                    q.get("right").asInt()
            );
            expectedAnswers.add(question.evaluate());
        }

        JsonNode solvedRes = postJson(
                "/api/instances/" + instanceId + "/submit-answer",
                aliceToken,
                Map.of("challengeType", "QUICK_MATH", "answers", expectedAnswers)
        );
        assertTrue(solvedRes.get("solved").asBoolean());
        assertEquals("AWAKE", solvedRes.get("status").asString());
        assertNotNull(solvedRes.get("wokenUpAt").asString());

        GroupEventMessage awakeEvent = bobEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(awakeEvent);
        assertEquals(GroupEventType.USER_WOKE_UP, awakeEvent.eventType());
        assertEquals(AlarmStatus.AWAKE, awakeEvent.status());
        assertNotNull(awakeEvent.wokenUpAt());

        // 10. Heartbeat after AWAKE must be rejected with 409 Conflict
        HttpClientErrorException conflictHb = assertThrows(
                HttpClientErrorException.class,
                () -> postJson("/api/instances/" + instanceId + "/heartbeat", aliceToken, null)
        );
        assertEquals(HttpStatus.CONFLICT, conflictHb.getStatusCode());

        // 11. Verify challenge_attempts row marked SOLVED in PostgreSQL
        String attemptStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM challenge_attempts WHERE alarm_instance_id = ?",
                String.class,
                instanceId
        );
        assertEquals("SOLVED", attemptStatus);
        assertTrue(outsiderEvents.isEmpty(), "Outsider must never receive events from a group they do not belong to");

        bobSession.disconnect();
        stompClient.stop();
    }

    @Test
    void miniSudokuAndMemorySequenceChallengesSolveEndToEnd() {
        String aliceToken = registerUser("puzzle@ws.dev", "puzzler", null, false);
        JsonNode group = postJson("/api/groups", aliceToken, Map.of("name", "Puzzle Squad"));
        String groupId = group.get("id").asString();

        JsonNode alarm = postJson("/api/alarms", aliceToken, Map.of(
                "groupId", groupId,
                "label", "Puzzle Alarm",
                "targetTime", "08:00:00",
                "timezone", "UTC",
                "isRecurring", true,
                "daysOfWeek", List.of(1, 2, 3, 4, 5, 6, 7)
        ));
        String alarmId = alarm.get("id").asString();

        // Test MEMORY_SEQUENCE
        JsonNode trigger1 = postJson("/api/demo/trigger-now/" + alarmId + "?immediate=true", aliceToken, null);
        String inst1 = trigger1.get("alarmInstanceId").asString();

        JsonNode startMem = postJson(
                "/api/instances/" + inst1 + "/start-solving",
                aliceToken,
                Map.of("challengeType", ChallengeType.MEMORY_SEQUENCE.name())
        );
        List<String> sequence = new ArrayList<>();
        for (JsonNode item : startMem.get("payload").get("sequence")) {
            sequence.add(item.asString());
        }
        JsonNode solveMem = postJson(
                "/api/instances/" + inst1 + "/submit-answer",
                aliceToken,
                Map.of("sequence", sequence)
        );
        assertTrue(solveMem.get("solved").asBoolean());
        assertEquals("AWAKE", solveMem.get("status").asString());

        // Test MINI_SUDOKU
        JsonNode trigger2 = postJson("/api/demo/trigger-now/" + alarmId + "?immediate=true", aliceToken, null);
        String inst2 = trigger2.get("alarmInstanceId").asString();

        JsonNode startSudoku = postJson(
                "/api/instances/" + inst2 + "/start-solving",
                aliceToken,
                Map.of("challengeType", ChallengeType.MINI_SUDOKU.name())
        );
        int[][] grid = new int[4][4];
        JsonNode puzzleNode = startSudoku.get("payload").get("puzzle");
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                grid[r][c] = puzzleNode.get(r).get(c).asInt();
            }
        }
        assertTrue(solve4x4Sudoku(grid, 0, 0), "Generated 4x4 Mini-Sudoku must be solvable");
        List<List<Integer>> solution = new ArrayList<>();
        for (int r = 0; r < 4; r++) {
            solution.add(List.of(grid[r][0], grid[r][1], grid[r][2], grid[r][3]));
        }

        JsonNode solveSudoku = postJson(
                "/api/instances/" + inst2 + "/submit-answer",
                aliceToken,
                Map.of("grid", solution)
        );
        assertTrue(solveSudoku.get("solved").asBoolean());
        assertEquals("AWAKE", solveSudoku.get("status").asString());
    }

    private static boolean solve4x4Sudoku(int[][] board, int row, int col) {
        if (row == 4) {
            return true;
        }
        int nextRow = (col == 3) ? row + 1 : row;
        int nextCol = (col == 3) ? 0 : col + 1;
        if (board[row][col] != 0) {
            return solve4x4Sudoku(board, nextRow, nextCol);
        }
        for (int val = 1; val <= 4; val++) {
            if (isValidPlacement(board, row, col, val)) {
                board[row][col] = val;
                if (solve4x4Sudoku(board, nextRow, nextCol)) {
                    return true;
                }
                board[row][col] = 0;
            }
        }
        return false;
    }

    private static boolean isValidPlacement(int[][] board, int row, int col, int val) {
        for (int i = 0; i < 4; i++) {
            if (board[row][i] == val || board[i][col] == val) {
                return false;
            }
        }
        int boxRow = (row / 2) * 2;
        int boxCol = (col / 2) * 2;
        for (int r = boxRow; r < boxRow + 2; r++) {
            for (int c = boxCol; c < boxCol + 2; c++) {
                if (board[r][c] == val) {
                    return false;
                }
            }
        }
        return true;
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

    private JsonNode getJson(String path, String token) {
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
        return objectMapper.readTree(response.getBody());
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

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private String wsUrl() {
        return "ws://localhost:" + port + "/ws";
    }
}
