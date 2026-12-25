package com.wakalrm.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val statusCode: Int, message: String) : Exception(message)

class WakAlrmApiClient(
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build(),
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun register(baseUrl: String, request: RegisterRequest): AuthResponse =
        executeJson("POST", "$baseUrl/api/auth/register", null, json.encodeToString(request))

    suspend fun login(baseUrl: String, request: LoginRequest): AuthResponse =
        executeJson("POST", "$baseUrl/api/auth/login", null, json.encodeToString(request))

    suspend fun getMe(baseUrl: String, token: String): UserProfile =
        executeJson("GET", "$baseUrl/api/auth/me", token, null)

    suspend fun updateProfile(
        baseUrl: String,
        token: String,
        request: UpdateProfileRequest
    ): UserProfile =
        executeJson("PATCH", "$baseUrl/api/auth/me", token, json.encodeToString(request))

    suspend fun listGroups(baseUrl: String, token: String): List<GroupSummary> =
        executeJson("GET", "$baseUrl/api/groups", token, null)

    suspend fun createGroup(baseUrl: String, token: String, name: String): GroupSummary =
        executeJson("POST", "$baseUrl/api/groups", token, json.encodeToString(CreateGroupRequest(name)))

    suspend fun joinGroup(baseUrl: String, token: String, inviteCode: String): GroupSummary =
        executeJson("POST", "$baseUrl/api/groups/join", token, json.encodeToString(JoinGroupRequest(inviteCode)))

    suspend fun getGroupBoard(baseUrl: String, token: String, groupId: String): GroupBoardResponse =
        executeJson("GET", "$baseUrl/api/groups/$groupId/board", token, null)

    suspend fun listAlarms(baseUrl: String, token: String, groupId: String? = null): List<AlarmResponse> {
        val url = if (groupId != null) "$baseUrl/api/alarms?groupId=$groupId" else "$baseUrl/api/alarms"
        return executeJson("GET", url, token, null)
    }

    suspend fun createAlarm(baseUrl: String, token: String, request: CreateAlarmRequest): AlarmResponse =
        executeJson("POST", "$baseUrl/api/alarms", token, json.encodeToString(request))

    suspend fun updateAlarm(
        baseUrl: String,
        token: String,
        alarmId: String,
        request: UpdateAlarmRequest
    ): AlarmResponse =
        executeJson("PATCH", "$baseUrl/api/alarms/$alarmId", token, json.encodeToString(request))

    suspend fun deleteAlarm(baseUrl: String, token: String, alarmId: String) {
        executeNoContent("DELETE", "$baseUrl/api/alarms/$alarmId", token)
    }

    suspend fun getInstanceDetail(
        baseUrl: String,
        token: String,
        instanceId: String
    ): AlarmInstanceDetailResponse =
        executeJson("GET", "$baseUrl/api/instances/$instanceId", token, null)

    suspend fun startSolving(
        baseUrl: String,
        token: String,
        instanceId: String,
        challengeType: ChallengeType? = null
    ): StartSolvingResponse {
        val body = if (challengeType != null) {
            json.encodeToString(StartSolvingRequest(challengeType))
        } else {
            "{}"
        }
        return executeJson("POST", "$baseUrl/api/instances/$instanceId/start-solving", token, body)
    }

    suspend fun heartbeat(baseUrl: String, token: String, instanceId: String): HeartbeatResponse =
        executeJson("POST", "$baseUrl/api/instances/$instanceId/heartbeat", token, "")

    suspend fun submitAnswer(
        baseUrl: String,
        token: String,
        instanceId: String,
        request: SubmitAnswerRequest
    ): SubmitAnswerResponse =
        executeJson(
            "POST",
            "$baseUrl/api/instances/$instanceId/submit-answer",
            token,
            json.encodeToString(request)
        )

    suspend fun getDemoTimers(baseUrl: String, token: String): DemoTimersResponse =
        executeJson("GET", "$baseUrl/api/demo/timers", token, null)

    suspend fun updateDemoTimers(
        baseUrl: String,
        token: String,
        request: DemoTimersRequest
    ): DemoTimersResponse =
        executeJson("POST", "$baseUrl/api/demo/timers", token, json.encodeToString(request))

    suspend fun triggerDemoNow(
        baseUrl: String,
        token: String,
        alarmId: String,
        immediate: Boolean = false
    ): DemoTriggerResponse {
        val query = if (immediate) "?immediate=true" else ""
        return executeJson("POST", "$baseUrl/api/demo/trigger-now/$alarmId$query", token, "")
    }

    suspend fun createSound(
        baseUrl: String,
        token: String,
        request: CreateSoundRequest
    ): CreateSoundResponse =
        executeJson("POST", "$baseUrl/api/sounds", token, json.encodeToString(request))

    suspend fun listSounds(baseUrl: String, token: String): List<SoundResponse> =
        executeJson("GET", "$baseUrl/api/sounds", token, null)

    suspend fun deleteSound(baseUrl: String, token: String, soundId: String) {
        executeNoContent("DELETE", "$baseUrl/api/sounds/$soundId", token)
    }

    suspend fun uploadAudioToPresignedUrl(
        uploadUrl: String,
        contentType: String,
        audioBytes: ByteArray
    ) = withContext(Dispatchers.IO) {
        val mediaType = contentType.toMediaType()
        val request = Request.Builder()
            .url(uploadUrl)
            .header("Content-Type", contentType)
            .put(audioBytes.toRequestBody(mediaType))
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawBody = response.body.string()
                throw ApiException(
                    response.code,
                    "Failed to upload audio to storage (HTTP ${response.code}): ${rawBody.take(160)}"
                )
            }
        }
    }

    suspend fun sendAudioNudge(
        baseUrl: String,
        token: String,
        instanceId: String,
        soundId: String
    ): SendAudioNudgeResponse =
        executeJson(
            "POST",
            "$baseUrl/api/instances/$instanceId/nudge",
            token,
            json.encodeToString(SendAudioNudgeRequest(soundId))
        )

    suspend fun requestCallEscalation(
        baseUrl: String,
        token: String,
        instanceId: String
    ): CallEscalationResponse =
        executeJson("POST", "$baseUrl/api/instances/$instanceId/call-escalation", token, "")

    private suspend inline fun <reified T> executeJson(
        method: String,
        url: String,
        token: String?,
        jsonBody: String?
    ): T = withContext(Dispatchers.IO) {
        val request = buildRequest(method, url, token, jsonBody)
        okHttpClient.newCall(request).execute().use { response ->
            val rawBody = response.body.string()
            if (!response.isSuccessful) {
                throw ApiException(response.code, parseErrorMessage(response.code, rawBody))
            }
            json.decodeFromString<T>(rawBody)
        }
    }

    private suspend fun executeNoContent(
        method: String,
        url: String,
        token: String?
    ) = withContext(Dispatchers.IO) {
        val request = buildRequest(method, url, token, null)
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val rawBody = response.body.string()
                throw ApiException(response.code, parseErrorMessage(response.code, rawBody))
            }
        }
    }

    private fun buildRequest(
        method: String,
        url: String,
        token: String?,
        jsonBody: String?
    ): Request {
        val builder = Request.Builder().url(url)
        if (!token.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $token")
        }
        val body: RequestBody? = when (method) {
            "POST", "PATCH", "PUT" -> (jsonBody ?: "").toRequestBody(jsonMediaType)
            else -> null
        }
        builder.method(method, body)
        return builder.build()
    }

    private fun parseErrorMessage(statusCode: Int, rawBody: String): String {
        if (rawBody.isBlank()) return "HTTP $statusCode"
        return try {
            val parsed = json.decodeFromString<ApiErrorResponse>(rawBody)
            val fieldSummary = parsed.fieldErrors?.entries
                ?.joinToString("; ") { "${it.key}: ${it.value}" }
            when {
                !fieldSummary.isNullOrBlank() -> "${parsed.message} ($fieldSummary)"
                parsed.message.isNotBlank() -> parsed.message
                else -> "HTTP $statusCode"
            }
        } catch (_: Exception) {
            "HTTP $statusCode: ${rawBody.take(180)}"
        }
    }
}
