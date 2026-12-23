package com.wakalrm.api.challenges;

import com.wakalrm.api.security.AuthenticatedUser;
import com.wakalrm.core.challenge.ChallengeType;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/instances")
public class AlarmInstanceController {

    private final AlarmInstanceLifecycleService lifecycleService;

    public AlarmInstanceController(AlarmInstanceLifecycleService lifecycleService) {
        this.lifecycleService = lifecycleService;
    }

    @GetMapping("/{id}")
    public AlarmInstanceDetailResponse getInstance(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return lifecycleService.getInstanceDetail(currentUser.userId(), id);
    }

    @PostMapping("/{id}/start-solving")
    public StartSolvingResponse startSolving(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @RequestBody(required = false) StartSolvingRequest request
    ) {
        ChallengeType requestedType = request != null ? request.challengeType() : null;
        return lifecycleService.startSolving(currentUser.userId(), id, requestedType);
    }

    @PostMapping("/{id}/heartbeat")
    public HeartbeatResponse heartbeat(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return lifecycleService.heartbeat(currentUser.userId(), id);
    }

    @PostMapping("/{id}/submit-answer")
    public SubmitAnswerResponse submitAnswer(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody SubmitAnswerRequest request
    ) {
        return lifecycleService.submitAnswer(currentUser.userId(), id, request);
    }
}
