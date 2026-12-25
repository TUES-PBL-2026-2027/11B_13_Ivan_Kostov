package com.wakalrm.android

import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.GroupEventMessage
import com.wakalrm.android.data.GroupEventType
import com.wakalrm.android.data.SessionStore
import com.wakalrm.android.data.StompWebSocketClient
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StompWebSocketClientTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun convertsHttpAndHttpsServerUrlsToWebSocketEndpoint() {
        assertEquals("ws://10.0.2.2:8080/ws", StompWebSocketClient.toWebSocketUrl("http://10.0.2.2:8080"))
        assertEquals("ws://localhost:8080/ws", StompWebSocketClient.toWebSocketUrl("http://localhost:8080/"))
        assertEquals("wss://wakalrm.example.com/ws", StompWebSocketClient.toWebSocketUrl("https://wakalrm.example.com/"))
    }

    @Test
    fun normalizesUserEnteredServerUrls() {
        assertEquals("http://10.0.2.2:8080", SessionStore.normalizeServerUrl("10.0.2.2:8080/"))
        assertEquals("http://localhost:8080", SessionStore.normalizeServerUrl("  http://localhost:8080/  "))
        assertEquals("http://10.0.2.2:8080", SessionStore.normalizeServerUrl(""))
    }

    @Test
    fun encodesConnectAndSubscribeFramesWithJwtHeader() {
        val connect = StompWebSocketClient.encodeConnectFrame("jwt-token-123")
        assertTrue(connect.startsWith("CONNECT\n"))
        assertTrue(connect.contains("Authorization:Bearer jwt-token-123\n"))
        assertTrue(connect.endsWith("\n\n\u0000"))

        val sub = StompWebSocketClient.encodeSubscribeFrame("sub-1", "/topic/groups/abc")
        assertTrue(sub.contains("id:sub-1\n"))
        assertTrue(sub.contains("destination:/topic/groups/abc\n"))
    }

    @Test
    fun parsesStompMessageFrameIntoGroupEventMessage() {
        val raw = """
            MESSAGE
            destination:/topic/groups/11111111-1111-1111-1111-111111111111
            content-type:application/json

            {"eventType":"CHALLENGE_TIMED_OUT","groupId":"11111111-1111-1111-1111-111111111111","alarmInstanceId":"22222222-2222-2222-2222-222222222222","alarmId":"33333333-3333-3333-3333-333333333333","userId":"44444444-4444-4444-4444-444444444444","username":"alice","status":"OVERSLEEPING","scheduledFor":"2026-12-27T07:00:00Z","occurredAt":"2026-12-27T07:02:15Z"}
        """.trimIndent() + "\u0000"

        val frames = StompWebSocketClient.parseStompFrames(raw)
        assertEquals(1, frames.size)
        assertEquals("MESSAGE", frames[0].command)

        val event = json.decodeFromString<GroupEventMessage>(frames[0].body)
        assertEquals(GroupEventType.CHALLENGE_TIMED_OUT, event.eventType)
        assertEquals(AlarmStatus.OVERSLEEPING, event.status)
        assertEquals("alice", event.username)
    }

    @Test
    fun parsesAudioNudgeSentEventWithPresignedPlaybackUrl() {
        val raw = """
            MESSAGE
            destination:/topic/groups/11111111-1111-1111-1111-111111111111
            content-type:application/json

            {"eventType":"AUDIO_NUDGE_SENT","groupId":"11111111-1111-1111-1111-111111111111","alarmInstanceId":"22222222-2222-2222-2222-222222222222","alarmId":"33333333-3333-3333-3333-333333333333","userId":"44444444-4444-4444-4444-444444444444","username":"alice","status":"OVERSLEEPING","scheduledFor":"2026-12-27T07:00:00Z","occurredAt":"2026-12-27T07:01:30Z","nudge":{"nudgeId":"55555555-5555-5555-5555-555555555555","senderUserId":"66666666-6666-6666-6666-666666666666","senderUsername":"bob","soundId":"77777777-7777-7777-7777-777777777777","soundTitle":"Airhorn Blast","mimeType":"audio/wav","durationSec":2,"playbackUrl":"http://localhost:9000/wakalrm-audio/sounds/clip.wav?X-Amz-Signature=abc","playbackUrlExpiresAt":"2026-12-27T07:06:30Z"}}
        """.trimIndent() + "\u0000"

        val frames = StompWebSocketClient.parseStompFrames(raw)
        assertEquals(1, frames.size)

        val event = json.decodeFromString<GroupEventMessage>(frames[0].body)
        assertEquals(GroupEventType.AUDIO_NUDGE_SENT, event.eventType)
        assertEquals("bob", event.nudge?.senderUsername)
        assertEquals("Airhorn Blast", event.nudge?.soundTitle)
        assertEquals(2, event.nudge?.durationSec)
        assertTrue(event.nudge?.playbackUrl?.contains("X-Amz-Signature=abc") == true)
    }

    @Test
    fun parsesEmergencyCallEscalatedEventWithoutPhoneNumber() {
        val raw = """
            MESSAGE
            destination:/topic/groups/11111111-1111-1111-1111-111111111111
            content-type:application/json

            {"eventType":"EMERGENCY_CALL_ESCALATED","groupId":"11111111-1111-1111-1111-111111111111","alarmInstanceId":"22222222-2222-2222-2222-222222222222","alarmId":"33333333-3333-3333-3333-333333333333","userId":"44444444-4444-4444-4444-444444444444","username":"alice","status":"CRITICAL_OVERSLEEP","scheduledFor":"2026-12-28T07:00:00Z","occurredAt":"2026-12-28T07:06:10Z","callEscalation":{"nudgeId":"88888888-8888-8888-8888-888888888888","callerUserId":"66666666-6666-6666-6666-666666666666","callerUsername":"bob"}}
        """.trimIndent() + "\u0000"

        val frames = StompWebSocketClient.parseStompFrames(raw)
        assertEquals(1, frames.size)

        val event = json.decodeFromString<GroupEventMessage>(frames[0].body)
        assertEquals(GroupEventType.EMERGENCY_CALL_ESCALATED, event.eventType)
        assertEquals(AlarmStatus.CRITICAL_OVERSLEEP, event.status)
        assertEquals("bob", event.callEscalation?.callerUsername)
    }
}
