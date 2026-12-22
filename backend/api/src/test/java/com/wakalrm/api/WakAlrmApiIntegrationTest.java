package com.wakalrm.api;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class WakAlrmApiIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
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
    }

    @Test
    void flywayV1MigrationAppliedAndSchemaConstraintsAreEnforced() {
        Integer appliedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = TRUE",
                Integer.class
        );
        assertEquals(1, appliedCount);

        // 1. CHECK constraint: allow_emergency_calls = true without phone_number must fail
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO users (email, username, password_hash, phone_number, allow_emergency_calls)
                VALUES ('bad@example.com', 'baduser', '$2a$10$hashhashhash', NULL, TRUE)
                """));

        // 2. Composite FK constraint: alarm referencing (group_id, user_id) NOT in group_members must fail
        UUID ownerId = jdbcTemplate.queryForObject("""
                INSERT INTO users (email, username, password_hash)
                VALUES ('owner@example.com', 'owner1', '$2a$10$hashhashhash')
                RETURNING id
                """, UUID.class);
        UUID outsiderId = jdbcTemplate.queryForObject("""
                INSERT INTO users (email, username, password_hash)
                VALUES ('outsider@example.com', 'outsider1', '$2a$10$hashhashhash')
                RETURNING id
                """, UUID.class);
        UUID groupId = jdbcTemplate.queryForObject("""
                INSERT INTO groups (name, invite_code, created_by)
                VALUES ('Morning Squad', 'TESTCODE', ?)
                RETURNING id
                """, UUID.class, ownerId);
        jdbcTemplate.update(
                "INSERT INTO group_members (group_id, user_id, role) VALUES (?, ?, 'OWNER')",
                groupId, ownerId
        );

        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO alarms (group_id, user_id, label, target_time, timezone, is_recurring, one_time_date)
                VALUES (?, ?, 'Illegal Alarm', '07:00', 'Europe/Sofia', TRUE, NULL)
                """, groupId, outsiderId));

        // 3. CHECK constraint: one-time alarm without one_time_date must fail
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update("""
                INSERT INTO alarms (group_id, user_id, label, target_time, timezone, is_recurring, one_time_date)
                VALUES (?, ?, 'Broken One-Time', '07:00', 'Europe/Sofia', FALSE, NULL)
                """, groupId, ownerId));
    }

    @Test
    void authRegisterLoginAndSecurityGuardsWork() throws Exception {
        // Unauthenticated request rejected with 401
        mockMvc.perform(get("/api/groups"))
                .andExpect(status().isUnauthorized());

        // Opt-in without phone rejected with 400
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "nophone@example.com",
                                "username", "nophone",
                                "password", "SuperSecret123",
                                "allowEmergencyCalls", true
                        ))))
                .andExpect(status().isBadRequest());

        // Invalid E.164 phone rejected with 400
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "badphone@example.com",
                                "username", "badphone",
                                "password", "SuperSecret123",
                                "phoneNumber", "0888123456",
                                "allowEmergencyCalls", false
                        ))))
                .andExpect(status().isBadRequest());

        // Valid register with BCrypt hash & JWT
        MvcResult regResult = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "Alice@Example.com",
                                "username", "alice",
                                "password", "SuperSecret123",
                                "phoneNumber", "+359888123456",
                                "allowEmergencyCalls", true
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andExpect(jsonPath("$.tokenType", is("Bearer")))
                .andExpect(jsonPath("$.user.email", is("alice@example.com")))
                .andExpect(jsonPath("$.user.username", is("alice")))
                .andExpect(jsonPath("$.user.allowEmergencyCalls", is(true)))
                .andReturn();

        String storedHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = 'alice@example.com'",
                String.class
        );
        assertNotEquals("SuperSecret123", storedHash);
        assertTrue(storedHash.startsWith("$2"), "Password must be BCrypt hashed");

        // Duplicate email returns 409
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "username", "alice2",
                                "password", "SuperSecret123"
                        ))))
                .andExpect(status().isConflict());

        // Login with wrong password returns 401
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "WrongPassword1"
                        ))))
                .andExpect(status().isUnauthorized());

        // Login with valid password succeeds and /api/auth/me works
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "alice@example.com",
                                "password", "SuperSecret123"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", notNullValue()))
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("accessToken").asString();

        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username", is("alice")))
                .andExpect(jsonPath("$.phoneNumber", is("+359888123456")));
    }

    @Test
    void groupsBoardNeverLeaksPhoneNumberAndAlarmsCrudManagesInstances() throws Exception {
        String alicePhone = "+359888765432";
        String aliceToken = registerAndGetToken("alice@wakalrm.dev", "alice", alicePhone, true);
        String bobToken = registerAndGetToken("bob@wakalrm.dev", "bob", null, false);
        String outsiderToken = registerAndGetToken("charlie@wakalrm.dev", "charlie", null, false);

        // Alice creates a group
        MvcResult createGroupRes = mockMvc.perform(post("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("name", "Early Birds"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name", is("Early Birds")))
                .andExpect(jsonPath("$.role", is("OWNER")))
                .andExpect(jsonPath("$.memberCount", is(1)))
                .andExpect(jsonPath("$.inviteCode", notNullValue()))
                .andReturn();

        JsonNode groupJson = objectMapper.readTree(createGroupRes.getResponse().getContentAsString());
        String groupId = groupJson.get("id").asString();
        String inviteCode = groupJson.get("inviteCode").asString();

        // Bob joins using invite code
        mockMvc.perform(post("/api/groups/join")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("inviteCode", inviteCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(groupId)))
                .andExpect(jsonPath("$.role", is("MEMBER")))
                .andExpect(jsonPath("$.memberCount", is(2)));

        // Both list their groups
        mockMvc.perform(get("/api/groups")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name", is("Early Birds")));

        // Outsider cannot view board or create alarms in the group
        mockMvc.perform(get("/api/groups/{id}/board", groupId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/alarms")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + outsiderToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groupId", groupId,
                                "label", "Intruder Alarm",
                                "targetTime", "07:00:00",
                                "isRecurring", true,
                                "daysOfWeek", List.of(1, 2, 3, 4, 5)
                        ))))
                .andExpect(status().isForbidden());

        // Alice creates a recurring alarm (Mon, Wed, Fri) -> auto-creates alarm_days + next SCHEDULED instance
        MvcResult recurringRes = mockMvc.perform(post("/api/alarms")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groupId", groupId,
                                "label", "Gym Morning",
                                "targetTime", "07:15:00",
                                "timezone", "Europe/Sofia",
                                "isRecurring", true,
                                "daysOfWeek", List.of(5, 1, 3)
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.label", is("Gym Morning")))
                .andExpect(jsonPath("$.isRecurring", is(true)))
                .andExpect(jsonPath("$.daysOfWeek", containsInAnyOrder(1, 3, 5)))
                .andExpect(jsonPath("$.nextInstance.id", notNullValue()))
                .andExpect(jsonPath("$.nextInstance.status", is("SCHEDULED")))
                .andExpect(jsonPath("$.nextInstance.scheduledFor", notNullValue()))
                .andReturn();

        String recurringAlarmId = objectMapper.readTree(recurringRes.getResponse().getContentAsString())
                .get("id").asString();

        // Bob creates a one-time alarm tomorrow
        LocalDate tomorrow = LocalDate.now().plusDays(2);
        MvcResult oneTimeRes = mockMvc.perform(post("/api/alarms")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "groupId", groupId,
                                "label", "Flight",
                                "targetTime", "05:30:00",
                                "timezone", "UTC",
                                "isRecurring", false,
                                "oneTimeDate", tomorrow.toString()
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isRecurring", is(false)))
                .andExpect(jsonPath("$.oneTimeDate", is(tomorrow.toString())))
                .andExpect(jsonPath("$.daysOfWeek", hasSize(0)))
                .andExpect(jsonPath("$.nextInstance.status", is("SCHEDULED")))
                .andReturn();

        String oneTimeAlarmId = objectMapper.readTree(oneTimeRes.getResponse().getContentAsString())
                .get("id").asString();

        // Group board returns both Alice and Bob's live statuses from v_group_live_status with ZERO phone leak
        MvcResult boardRes = mockMvc.perform(get("/api/groups/{id}/board", groupId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupName", is("Early Birds")))
                .andExpect(jsonPath("$.entries", hasSize(2)))
                .andExpect(jsonPath("$.entries[0].username", is("alice")))
                .andExpect(jsonPath("$.entries[0].status", is("SCHEDULED")))
                .andExpect(jsonPath("$.entries[0].allowEmergencyCalls", is(true)))
                .andExpect(jsonPath("$.entries[1].username", is("bob")))
                .andExpect(jsonPath("$.entries[1].status", is("SCHEDULED")))
                .andExpect(jsonPath("$.entries[1].allowEmergencyCalls", is(false)))
                .andReturn();

        String boardRawJson = boardRes.getResponse().getContentAsString();
        assertFalse(boardRawJson.contains("phoneNumber"), "Board response must not expose phoneNumber key");
        assertFalse(boardRawJson.contains("phone_number"), "Board response must not expose phone_number key");
        assertFalse(boardRawJson.contains(alicePhone), "Board response must never leak user's actual phone number");

        // Bob cannot modify Alice's alarm
        mockMvc.perform(patch("/api/alarms/{id}", recurringAlarmId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("label", "Hacked"))))
                .andExpect(status().isForbidden());

        // Alice updates her alarm (disables it -> pending SCHEDULED instance removed; then re-enables with new time)
        mockMvc.perform(patch("/api/alarms/{id}", recurringAlarmId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("enabled", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled", is(false)))
                .andExpect(jsonPath("$.nextInstance", nullValue()));

        mockMvc.perform(patch("/api/alarms/{id}", recurringAlarmId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "enabled", true,
                                "targetTime", "06:45:00",
                                "daysOfWeek", List.of(2, 4)
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled", is(true)))
                .andExpect(jsonPath("$.daysOfWeek", containsInAnyOrder(2, 4)))
                .andExpect(jsonPath("$.nextInstance.status", is("SCHEDULED")));

        // Alice lists her alarms
        mockMvc.perform(get("/api/alarms")
                        .param("groupId", groupId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id", is(recurringAlarmId)));

        // Bob deletes his one-time alarm -> 204 and cascades alarm_instances
        mockMvc.perform(delete("/api/alarms/{id}", oneTimeAlarmId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNoContent());

        Integer remainingInstances = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM alarm_instances WHERE alarm_id = ?",
                Integer.class,
                UUID.fromString(oneTimeAlarmId)
        );
        assertEquals(0, remainingInstances);
    }

    private String registerAndGetToken(
            String email,
            String username,
            String phoneNumber,
            boolean allowEmergencyCalls
    ) throws Exception {
        var body = new java.util.HashMap<String, Object>();
        body.put("email", email);
        body.put("username", username);
        body.put("password", "Password123!");
        if (phoneNumber != null) {
            body.put("phoneNumber", phoneNumber);
        }
        body.put("allowEmergencyCalls", allowEmergencyCalls);

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andReturn();

        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accessToken").asString();
    }
}
