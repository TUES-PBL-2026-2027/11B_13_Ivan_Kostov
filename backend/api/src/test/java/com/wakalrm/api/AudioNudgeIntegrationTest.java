package com.wakalrm.api;

import com.wakalrm.core.alarm.AlarmStatus;
import com.wakalrm.core.port.AudioConstraints;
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
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.Type;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "wakalrm.realtime.redis-enabled=true",
                "wakalrm.demo.enabled=true",
                "wakalrm.minio.auto-create-bucket=true",
                "wakalrm.nudge.cooldown-seconds=2"
        }
)
@ActiveProfiles("test")
@Testcontainers
class AudioNudgeIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379);

    @Container
    static GenericContainer<?> minio = new GenericContainer<>("pgsty/minio:latest")
            .withExposedPorts(9000)
            .withEnv("MINIO_ROOT_USER", "wakalrm_minio")
            .withEnv("MINIO_ROOT_PASSWORD", "wakalrm_minio_dev")
            .withCommand("server", "/data")
            .waitingFor(Wait.forHttp("/minio/health/live").forPort(9000).withStartupTimeout(Duration.ofSeconds(30)));

    @DynamicPropertySource
    static void externalServiceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("wakalrm.minio.endpoint", () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("wakalrm.minio.public-endpoint", () -> "http://" + minio.getHost() + ":" + minio.getMappedPort(9000));
        registry.add("wakalrm.minio.access-key", () -> "wakalrm_minio");
        registry.add("wakalrm.minio.secret-key", () -> "wakalrm_minio_dev");
        registry.add("wakalrm.minio.bucket", () -> "wakalrm-audio-test");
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
    private final HttpClient httpClient = HttpClient.newHttpClient();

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
    void customSoundValidationRejectsInvalidMimeDurationAndSize() {
        String bobToken = registerUser("bob@audio.dev", "bob", null, false);

        // Unsupported MIME type -> 400
        HttpClientErrorException badMime = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/sounds", bobToken, Map.of(
                        "title", "Video Clip",
                        "mimeType", "video/mp4",
                        "durationSec", 3,
                        "fileSizeBytes", 1024
                ))
        );
        assertEquals(HttpStatus.BAD_REQUEST, badMime.getStatusCode());

        // Duration > 10s -> 400
        HttpClientErrorException tooLong = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/sounds", bobToken, Map.of(
                        "title", "Long Song",
                        "mimeType", "audio/mpeg",
                        "durationSec", AudioConstraints.MAX_DURATION_SECONDS + 1,
                        "fileSizeBytes", 1024
                ))
        );
        assertEquals(HttpStatus.BAD_REQUEST, tooLong.getStatusCode());

        // File size > 2 MiB -> 400
        HttpClientErrorException tooLarge = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/sounds", bobToken, Map.of(
                        "title", "Huge WAV",
                        "mimeType", "audio/wav",
                        "durationSec", 5,
                        "fileSizeBytes", AudioConstraints.MAX_FILE_SIZE_BYTES + 1
                ))
        );
        assertEquals(HttpStatus.BAD_REQUEST, tooLarge.getStatusCode());
    }

    @Test
    void fullCustomAudioNudgeLifecycleWithMinioPresignedUploadRedisCooldownAndWebSocketPlayback() throws Exception {
        String alicePhone = "+359888777666";
        String aliceToken = registerUser("alice@nudge.dev", "alice", alicePhone, true);
        String bobToken = registerUser("bob@nudge.dev", "bob", null, false);
        String eveToken = registerUser("eve@nudge.dev", "eve", null, false);

        // Alice creates group, Bob joins
        JsonNode group = postJson("/api/groups", aliceToken, Map.of("name", "Wake Squad"));
        UUID groupId = UUID.fromString(group.get("id").asString());
        postJson("/api/groups/join", bobToken, Map.of("inviteCode", group.get("inviteCode").asString()));

        // Alice creates an alarm (initially SCHEDULED)
        JsonNode alarm = postJson("/api/alarms", aliceToken, Map.of(
                "groupId", groupId.toString(),
                "label", "7 AM Standup",
                "targetTime", "07:00:00",
                "timezone", "Europe/Sofia",
                "isRecurring", true,
                "daysOfWeek", List.of(1, 2, 3, 4, 5)
        ));
        UUID alarmId = UUID.fromString(alarm.get("id").asString());
        UUID scheduledInstanceId = UUID.fromString(alarm.get("nextInstance").get("id").asString());

        // 1. Bob creates a custom sound and uploads real bytes via MinIO presigned PUT URL
        byte[] sampleWavBytes = "RIFF\u0024\u0000\u0000\u0000WAVEfmt wakalrm-test-audio-bytes!".getBytes(StandardCharsets.ISO_8859_1);
        JsonNode createdSound = postJson("/api/sounds", bobToken, Map.of(
                "title", "Airhorn Blast",
                "mimeType", "audio/wav",
                "durationSec", 3,
                "fileSizeBytes", sampleWavBytes.length
        ));
        UUID soundId = UUID.fromString(createdSound.get("id").asString());
        String uploadUrl = createdSound.get("uploadUrl").asString();
        assertEquals("audio/wav", createdSound.get("requiredContentType").asString());

        HttpResponse<Void> putResponse = httpClient.send(
                HttpRequest.newBuilder(URI.create(uploadUrl))
                        .header("Content-Type", "audio/wav")
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(sampleWavBytes))
                        .build(),
                HttpResponse.BodyHandlers.discarding()
        );
        assertEquals(200, putResponse.statusCode(), "MinIO presigned PUT upload must succeed");

        // Verify GET /api/sounds lists Bob's clip with working presigned playback URL
        JsonNode bobSounds = getJson("/api/sounds", bobToken);
        assertEquals(1, bobSounds.size());
        assertEquals("Airhorn Blast", bobSounds.get(0).get("title").asString());
        String listPlaybackUrl = bobSounds.get(0).get("playbackUrl").asString();
        HttpResponse<byte[]> listGetResponse = httpClient.send(
                HttpRequest.newBuilder(URI.create(listPlaybackUrl)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()
        );
        assertEquals(200, listGetResponse.statusCode());
        assertArrayEquals(sampleWavBytes, listGetResponse.body());

        // 2. Prank protection: nudging while SCHEDULED (before alarm time) must be rejected (409)
        HttpClientErrorException scheduledReject = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + scheduledInstanceId + "/nudge", bobToken, Map.of("soundId", soundId.toString()))
        );
        assertEquals(HttpStatus.CONFLICT, scheduledReject.getStatusCode());

        // Trigger alarm -> RINGING; nudging during grace period must still be rejected (409)
        JsonNode triggerRes = postJson("/api/demo/trigger-now/" + alarmId + "?immediate=true", aliceToken, null);
        UUID activeInstanceId = UUID.fromString(triggerRes.get("alarmInstanceId").asString());
        HttpClientErrorException ringingReject = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + activeInstanceId + "/nudge", bobToken, Map.of("soundId", soundId.toString()))
        );
        assertEquals(HttpStatus.CONFLICT, ringingReject.getStatusCode());

        // Move Alice's alarm instance into OVERSLEEPING
        jdbcTemplate.update(
                "UPDATE alarm_instances SET status = 'OVERSLEEPING', oversleep_started_at = NOW() WHERE id = ?",
                activeInstanceId
        );

        // Outsider Eve cannot nudge Alice (403)
        HttpClientErrorException outsiderReject = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + activeInstanceId + "/nudge", eveToken, Map.of("soundId", soundId.toString()))
        );
        assertEquals(HttpStatus.FORBIDDEN, outsiderReject.getStatusCode());

        // Alice cannot nudge herself (409)
        HttpClientErrorException selfReject = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + activeInstanceId + "/nudge", aliceToken, Map.of("soundId", soundId.toString()))
        );
        assertEquals(HttpStatus.CONFLICT, selfReject.getStatusCode());

        // 3. Alice connects to STOMP WebSocket and subscribes to /topic/groups/{groupId}
        WebSocketStompClient stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new JacksonJsonMessageConverter());
        BlockingQueue<GroupEventMessage> aliceEvents = new LinkedBlockingQueue<>();

        StompHeaders aliceHeaders = new StompHeaders();
        aliceHeaders.add("Authorization", "Bearer " + aliceToken);
        StompSession aliceSession = stompClient.connectAsync(
                wsUrl(),
                new WebSocketHttpHeaders(),
                aliceHeaders,
                new StompSessionHandlerAdapter() {}
        ).get(5, TimeUnit.SECONDS);

        aliceSession.subscribe(RealtimeChannels.groupTopic(groupId), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return GroupEventMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                aliceEvents.add((GroupEventMessage) payload);
            }
        });
        Thread.sleep(250);

        // 4. Bob nudges oversleeping Alice -> succeeds, logs AUDIO nudge, sets Redis TTL, pushes WS event
        JsonNode nudgeRes = postJson(
                "/api/instances/" + activeInstanceId + "/nudge",
                bobToken,
                Map.of("soundId", soundId.toString())
        );
        assertEquals("bob", nudgeRes.get("senderUsername").asString());
        assertEquals("alice", nudgeRes.get("targetUsername").asString());
        assertEquals("Airhorn Blast", nudgeRes.get("soundTitle").asString());
        assertEquals(2, nudgeRes.get("cooldownSeconds").asLong());

        // Verify Alice immediately receives AUDIO_NUDGE_SENT via Redis Pub/Sub -> STOMP WebSocket
        GroupEventMessage wsNudge = aliceEvents.poll(5, TimeUnit.SECONDS);
        assertNotNull(wsNudge, "Alice must receive AUDIO_NUDGE_SENT over WebSocket");
        assertEquals(GroupEventType.AUDIO_NUDGE_SENT, wsNudge.eventType());
        assertEquals(AlarmStatus.OVERSLEEPING, wsNudge.status());
        assertNotNull(wsNudge.nudge());
        assertEquals("bob", wsNudge.nudge().senderUsername());
        assertEquals("Airhorn Blast", wsNudge.nudge().soundTitle());
        assertFalse(objectMapper.writeValueAsString(wsNudge).contains(alicePhone),
                "WebSocket nudge event must never leak phone_number");

        // Verify Alice's phone can download the exact clip from the WebSocket presigned playback URL
        HttpResponse<byte[]> wsPlaybackRes = httpClient.send(
                HttpRequest.newBuilder(URI.create(wsNudge.nudge().playbackUrl())).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()
        );
        assertEquals(200, wsPlaybackRes.statusCode());
        assertArrayEquals(sampleWavBytes, wsPlaybackRes.body());

        // 5. Tapping Nudge again within cooldown returns HTTP 429 Too Many Requests + Retry-After header
        HttpClientErrorException cooldownReject = assertThrows(HttpClientErrorException.class, () ->
                postJson("/api/instances/" + activeInstanceId + "/nudge", bobToken, Map.of("soundId", soundId.toString()))
        );
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, cooldownReject.getStatusCode());
        assertNotNull(cooldownReject.getResponseHeaders());
        assertNotNull(cooldownReject.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER));
        assertTrue(cooldownReject.getResponseBodyAsString().toLowerCase().contains("cooldown"));

        // 6. After Redis TTL expires (2s), Bob can nudge again
        Thread.sleep(2300);
        JsonNode secondNudge = postJson(
                "/api/instances/" + activeInstanceId + "/nudge",
                bobToken,
                Map.of("soundId", soundId.toString())
        );
        assertNotNull(secondNudge.get("nudgeId").asString());

        // Verify 2 AUDIO rows logged in PostgreSQL nudges table and returned by history endpoint
        Integer nudgeCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM nudges WHERE alarm_instance_id = ? AND nudge_type = 'AUDIO'",
                Integer.class,
                activeInstanceId
        );
        assertEquals(2, nudgeCount);

        JsonNode history = getJson("/api/instances/" + activeInstanceId + "/nudges", aliceToken);
        assertEquals(2, history.size());
        assertEquals("AUDIO", history.get(0).get("nudgeType").asString());
        assertEquals("Airhorn Blast", history.get(0).get("soundTitle").asString());

        // 7. Bob deletes sound (soft delete in DB so nudges FK ON DELETE RESTRICT is preserved, object removed from MinIO)
        deleteRequest("/api/sounds/" + soundId, bobToken);
        assertEquals(0, getJson("/api/sounds", bobToken).size());

        HttpResponse<Void> deletedGetRes = httpClient.send(
                HttpRequest.newBuilder(URI.create(listPlaybackUrl)).GET().build(),
                HttpResponse.BodyHandlers.discarding()
        );
        assertEquals(404, deletedGetRes.statusCode(), "Deleted sound object must be removed from MinIO");

        aliceSession.disconnect();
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

    private void deleteRequest(String path, String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        ResponseEntity<Void> response = restTemplate.exchange(
                baseUrl() + path,
                HttpMethod.DELETE,
                new HttpEntity<>(headers),
                Void.class
        );
        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    }

    private String baseUrl() {
        return "http://localhost:" + port;
    }

    private String wsUrl() {
        return "ws://localhost:" + port + "/ws";
    }
}
