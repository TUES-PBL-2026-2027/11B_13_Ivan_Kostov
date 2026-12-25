package com.wakalrm.android.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

@Serializable
enum class AlarmStatus {
    SCHEDULED,
    RINGING,
    OVERSLEEPING,
    CRITICAL_OVERSLEEP,
    SOLVING,
    AWAKE;

    fun isRingingOrOversleeping(): Boolean =
        this == RINGING || this == OVERSLEEPING || this == CRITICAL_OVERSLEEP

    fun isActiveAlarm(): Boolean =
        isRingingOrOversleeping() || this == SOLVING
}

@Serializable
enum class ChallengeType {
    QUICK_MATH,
    MINI_SUDOKU,
    MEMORY_SEQUENCE
}

@Serializable
enum class GroupEventType {
    ALARM_TRIGGERED,
    USER_OVERSLEPT,
    USER_CRITICAL_OVERSLEEP,
    SOLVING_STARTED,
    CHALLENGE_TIMED_OUT,
    USER_WOKE_UP,
    AUDIO_NUDGE_SENT,
    EMERGENCY_CALL_ESCALATED
}

@Serializable
data class ApiErrorResponse(
    val status: Int = 0,
    val error: String = "",
    val message: String = "Request failed",
    val fieldErrors: Map<String, String>? = null
)

@Serializable
data class RegisterRequest(
    val email: String,
    val username: String,
    val password: String,
    val phoneNumber: String? = null,
    val allowEmergencyCalls: Boolean = false
)

@Serializable
data class LoginRequest(
    val email: String,
    val password: String
)

@Serializable
data class UserProfile(
    val id: String,
    val email: String,
    val username: String,
    val phoneNumber: String? = null,
    val allowEmergencyCalls: Boolean = false,
    val createdAt: String? = null
)

@Serializable
data class AuthResponse(
    val accessToken: String,
    val tokenType: String,
    val user: UserProfile
)

@Serializable
data class CreateGroupRequest(val name: String)

@Serializable
data class JoinGroupRequest(val inviteCode: String)

@Serializable
data class GroupSummary(
    val id: String,
    val name: String,
    val inviteCode: String,
    val role: String,
    val memberCount: Long,
    val createdAt: String? = null
)

@Serializable
data class GroupBoardEntry(
    val userId: String,
    val username: String,
    val alarmId: String? = null,
    val alarmInstanceId: String? = null,
    val scheduledFor: String? = null,
    val status: AlarmStatus? = null,
    val oversleepStartedAt: String? = null,
    val wokenUpAt: String? = null,
    val allowEmergencyCalls: Boolean = false
)

@Serializable
data class GroupBoardResponse(
    val groupId: String,
    val groupName: String,
    val inviteCode: String,
    val entries: List<GroupBoardEntry>
)

@Serializable
data class AlarmInstanceSummary(
    val id: String,
    val scheduledFor: String,
    val status: AlarmStatus
)

@Serializable
data class AlarmResponse(
    val id: String,
    val groupId: String,
    val userId: String,
    val label: String? = null,
    val targetTime: String,
    val timezone: String,
    val isRecurring: Boolean,
    val oneTimeDate: String? = null,
    val daysOfWeek: List<Int> = emptyList(),
    val enabled: Boolean,
    val createdAt: String? = null,
    val nextInstance: AlarmInstanceSummary? = null
)

@Serializable
data class CreateAlarmRequest(
    val groupId: String,
    val label: String? = null,
    val targetTime: String,
    val timezone: String,
    val isRecurring: Boolean,
    val oneTimeDate: String? = null,
    val daysOfWeek: List<Int> = emptyList(),
    val enabled: Boolean = true
)

@Serializable
data class UpdateAlarmRequest(
    val label: String? = null,
    val targetTime: String? = null,
    val timezone: String? = null,
    val isRecurring: Boolean? = null,
    val oneTimeDate: String? = null,
    val daysOfWeek: List<Int>? = null,
    val enabled: Boolean? = null
)

@Serializable
data class DemoTimersRequest(
    val gracePeriodSeconds: Long? = null,
    val idleTimeoutSeconds: Long? = null,
    val criticalOversleepSeconds: Long? = null,
    val resetToDefaults: Boolean? = null
)

@Serializable
data class DemoTimersResponse(
    val gracePeriodSeconds: Long,
    val idleTimeoutSeconds: Long,
    val criticalOversleepSeconds: Long,
    val demoMode: Boolean
)

@Serializable
data class DemoTriggerResponse(
    val alarmInstanceId: String,
    val alarmId: String,
    val groupId: String,
    val scheduledFor: String,
    val status: AlarmStatus,
    val ringStartedAt: String? = null
)

@Serializable
data class StartSolvingRequest(
    val challengeType: ChallengeType? = null
)

@Serializable
data class StartSolvingResponse(
    val alarmInstanceId: String,
    val attemptId: String,
    val status: AlarmStatus,
    val challengeType: ChallengeType,
    val payload: JsonObject,
    val startedAt: String,
    val lastActivityAt: String,
    val idleTimeoutSeconds: Long
)

@Serializable
data class HeartbeatResponse(
    val alarmInstanceId: String,
    val status: AlarmStatus,
    val lastActivityAt: String,
    val idleTimeoutSeconds: Long
)

@Serializable
data class SubmitAnswerRequest(
    val challengeType: ChallengeType? = null,
    val answers: List<Int>? = null,
    val grid: List<List<Int>>? = null,
    val sequence: List<String>? = null
)

@Serializable
data class SubmitAnswerResponse(
    val alarmInstanceId: String,
    val attemptId: String,
    val status: AlarmStatus,
    val solved: Boolean,
    val wokenUpAt: String? = null,
    val lastActivityAt: String? = null,
    val message: String
)

@Serializable
data class ActiveChallengeResponse(
    val attemptId: String,
    val challengeType: ChallengeType,
    val payload: JsonObject,
    val startedAt: String
)

@Serializable
data class AlarmInstanceDetailResponse(
    val id: String,
    val alarmId: String,
    val groupId: String,
    val userId: String,
    val username: String,
    val scheduledFor: String,
    val status: AlarmStatus,
    val ringStartedAt: String? = null,
    val oversleepStartedAt: String? = null,
    val lastActivityAt: String? = null,
    val wokenUpAt: String? = null,
    val activeChallenge: ActiveChallengeResponse? = null
)

@Serializable
data class AudioNudgePayloadDto(
    val nudgeId: String,
    val senderUserId: String,
    val senderUsername: String,
    val soundId: String,
    val soundTitle: String,
    val mimeType: String,
    val durationSec: Int,
    val playbackUrl: String,
    val playbackUrlExpiresAt: String
)

@Serializable
data class UpdateProfileRequest(
    val phoneNumber: String? = null,
    val allowEmergencyCalls: Boolean
)

@Serializable
data class CallEscalationPayloadDto(
    val nudgeId: String,
    val callerUserId: String,
    val callerUsername: String
)

@Serializable
data class CallEscalationResponse(
    val nudgeId: String,
    val alarmInstanceId: String,
    val groupId: String,
    val targetUserId: String,
    val targetUsername: String,
    val callerUserId: String,
    val callerUsername: String,
    val phoneNumber: String,
    val dialUri: String,
    val sentAt: String
)

@Serializable
data class GroupEventMessage(
    val eventType: GroupEventType,
    val groupId: String,
    val alarmInstanceId: String,
    val alarmId: String,
    val userId: String,
    val username: String,
    val status: AlarmStatus,
    val scheduledFor: String,
    val ringStartedAt: String? = null,
    val oversleepStartedAt: String? = null,
    val lastActivityAt: String? = null,
    val wokenUpAt: String? = null,
    val occurredAt: String,
    val nudge: AudioNudgePayloadDto? = null,
    val callEscalation: CallEscalationPayloadDto? = null
)

@Serializable
data class CreateSoundRequest(
    val title: String,
    val mimeType: String,
    val durationSec: Int,
    val fileSizeBytes: Int
)

@Serializable
data class CreateSoundResponse(
    val id: String,
    val ownerId: String,
    val title: String,
    val mimeType: String,
    val durationSec: Int,
    val fileSizeBytes: Int,
    val createdAt: String,
    val uploadUrl: String,
    val uploadUrlExpiresAt: String,
    val requiredContentType: String
)

@Serializable
data class SoundResponse(
    val id: String,
    val ownerId: String,
    val title: String,
    val mimeType: String,
    val durationSec: Int,
    val fileSizeBytes: Int,
    val createdAt: String,
    val playbackUrl: String,
    val playbackUrlExpiresAt: String
)

@Serializable
data class SendAudioNudgeRequest(
    val soundId: String
)

@Serializable
data class SendAudioNudgeResponse(
    val nudgeId: String,
    val alarmInstanceId: String,
    val groupId: String,
    val targetUserId: String,
    val targetUsername: String,
    val senderUserId: String,
    val senderUsername: String,
    val soundId: String,
    val soundTitle: String,
    val mimeType: String,
    val durationSec: Int,
    val playbackUrl: String,
    val playbackUrlExpiresAt: String,
    val cooldownSeconds: Long,
    val sentAt: String
)

@Serializable
data class QuickMathQuestionDto(
    val left: Int,
    val operator: String,
    val right: Int
) {
    fun formattedExpression(): String = "$left $operator $right"
}

@Serializable
data class QuickMathPayloadDto(
    val questions: List<QuickMathQuestionDto>
)

@Serializable
data class MiniSudokuPayloadDto(
    val puzzle: List<List<Int>>
)

@Serializable
data class MemorySequencePayloadDto(
    val sequence: List<String>,
    val palette: List<String>
)

sealed interface ParsedChallengePayload {
    data class QuickMath(val questions: List<QuickMathQuestionDto>) : ParsedChallengePayload
    data class MiniSudoku(val puzzle: List<List<Int>>) : ParsedChallengePayload
    data class MemorySequence(val sequence: List<String>, val palette: List<String>) : ParsedChallengePayload

    companion object {
        fun parse(type: ChallengeType, payload: JsonObject, json: Json): ParsedChallengePayload =
            when (type) {
                ChallengeType.QUICK_MATH -> {
                    val dto = json.decodeFromJsonElement<QuickMathPayloadDto>(payload)
                    QuickMath(dto.questions)
                }
                ChallengeType.MINI_SUDOKU -> {
                    val dto = json.decodeFromJsonElement<MiniSudokuPayloadDto>(payload)
                    MiniSudoku(dto.puzzle)
                }
                ChallengeType.MEMORY_SEQUENCE -> {
                    val dto = json.decodeFromJsonElement<MemorySequencePayloadDto>(payload)
                    MemorySequence(dto.sequence, dto.palette)
                }
            }
    }
}
