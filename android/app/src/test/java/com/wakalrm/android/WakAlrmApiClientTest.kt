package com.wakalrm.android

import com.wakalrm.android.data.AlarmStatus
import com.wakalrm.android.data.ApiException
import com.wakalrm.android.data.ChallengeType
import com.wakalrm.android.data.DemoTimersRequest
import com.wakalrm.android.data.LoginRequest
import com.wakalrm.android.data.ParsedChallengePayload
import com.wakalrm.android.data.SubmitAnswerRequest
import com.wakalrm.android.data.WakAlrmApiClient
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WakAlrmApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: WakAlrmApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = WakAlrmApiClient()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun loginAndPuzzleFlowParseAllThreeChallengeTypes() = runTest {
        val baseUrl = server.url("").toString().trimEnd('/')

        // 1. Login
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "accessToken": "tok-abc",
                      "tokenType": "Bearer",
                      "user": {
                        "id": "u-1",
                        "email": "alice@test.dev",
                        "username": "alice",
                        "allowEmergencyCalls": false
                      }
                    }
                """.trimIndent()
            )
        )
        val auth = client.login(baseUrl, LoginRequest("alice@test.dev", "Password123!"))
        assertEquals("tok-abc", auth.accessToken)
        assertEquals("alice", auth.user.username)

        // 2. Start solving QUICK_MATH
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "alarmInstanceId": "inst-1",
                      "attemptId": "att-1",
                      "status": "SOLVING",
                      "challengeType": "QUICK_MATH",
                      "payload": {
                        "questions": [
                          {"left": 7, "operator": "+", "right": 5},
                          {"left": 9, "operator": "*", "right": 3}
                        ]
                      },
                      "startedAt": "2026-12-27T07:00:00Z",
                      "lastActivityAt": "2026-12-27T07:00:00Z",
                      "idleTimeoutSeconds": 10
                    }
                """.trimIndent()
            )
        )
        val startMath = client.startSolving(baseUrl, "tok-abc", "inst-1", ChallengeType.QUICK_MATH)
        val parsedMath = ParsedChallengePayload.parse(startMath.challengeType, startMath.payload, client.json)
        assertTrue(parsedMath is ParsedChallengePayload.QuickMath)
        assertEquals(2, (parsedMath as ParsedChallengePayload.QuickMath).questions.size)
        assertEquals("7 + 5", parsedMath.questions[0].formattedExpression())

        // 3. Start solving MINI_SUDOKU
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "alarmInstanceId": "inst-2",
                      "attemptId": "att-2",
                      "status": "SOLVING",
                      "challengeType": "MINI_SUDOKU",
                      "payload": {
                        "puzzle": [[1,0,3,4],[3,4,1,0],[2,1,4,3],[4,3,0,1]]
                      },
                      "startedAt": "2026-12-27T07:00:00Z",
                      "lastActivityAt": "2026-12-27T07:00:00Z",
                      "idleTimeoutSeconds": 10
                    }
                """.trimIndent()
            )
        )
        val startSudoku = client.startSolving(baseUrl, "tok-abc", "inst-2", ChallengeType.MINI_SUDOKU)
        val parsedSudoku = ParsedChallengePayload.parse(startSudoku.challengeType, startSudoku.payload, client.json)
        assertTrue(parsedSudoku is ParsedChallengePayload.MiniSudoku)
        assertEquals(4, (parsedSudoku as ParsedChallengePayload.MiniSudoku).puzzle.size)

        // 4. Start solving MEMORY_SEQUENCE & submit answer
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "alarmInstanceId": "inst-3",
                      "attemptId": "att-3",
                      "status": "SOLVING",
                      "challengeType": "MEMORY_SEQUENCE",
                      "payload": {
                        "sequence": ["RED", "BLUE", "GREEN"],
                        "palette": ["RED", "BLUE", "GREEN", "YELLOW"]
                      },
                      "startedAt": "2026-12-27T07:00:00Z",
                      "lastActivityAt": "2026-12-27T07:00:00Z",
                      "idleTimeoutSeconds": 10
                    }
                """.trimIndent()
            )
        )
        val startMem = client.startSolving(baseUrl, "tok-abc", "inst-3", ChallengeType.MEMORY_SEQUENCE)
        val parsedMem = ParsedChallengePayload.parse(startMem.challengeType, startMem.payload, client.json)
        assertTrue(parsedMem is ParsedChallengePayload.MemorySequence)
        assertEquals(listOf("RED", "BLUE", "GREEN"), (parsedMem as ParsedChallengePayload.MemorySequence).sequence)

        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "alarmInstanceId": "inst-3",
                      "attemptId": "att-3",
                      "status": "AWAKE",
                      "solved": true,
                      "wokenUpAt": "2026-12-27T07:00:25Z",
                      "lastActivityAt": "2026-12-27T07:00:25Z",
                      "message": "Challenge solved! You are now awake."
                    }
                """.trimIndent()
            )
        )
        val submitRes = client.submitAnswer(
            baseUrl,
            "tok-abc",
            "inst-3",
            SubmitAnswerRequest(challengeType = ChallengeType.MEMORY_SEQUENCE, sequence = listOf("RED", "BLUE", "GREEN"))
        )
        assertTrue(submitRes.solved)
        assertEquals(AlarmStatus.AWAKE, submitRes.status)
    }

    @Test
    fun parsesBackendApiErrorMessagesCleanly() = runTest {
        val baseUrl = server.url("").toString().trimEnd('/')
        server.enqueue(
            MockResponse(
                code = 409,
                body = """{"status":409,"error":"Conflict","message":"Alarm already has an active instance in progress"}"""
            )
        )

        var caught: ApiException? = null
        try {
            client.updateDemoTimers(baseUrl, "tok-abc", DemoTimersRequest(gracePeriodSeconds = 5))
        } catch (ex: ApiException) {
            caught = ex
        }
        assertEquals(409, caught?.statusCode)
        assertEquals("Alarm already has an active instance in progress", caught?.message)
    }
}
