package com.wakalrm.api.nudges;

import com.wakalrm.api.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/instances")
public class NudgeController {

    private final NudgeService nudgeService;

    public NudgeController(NudgeService nudgeService) {
        this.nudgeService = nudgeService;
    }

    @PostMapping("/{id}/nudge")
    public SendAudioNudgeResponse sendAudioNudge(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody SendAudioNudgeRequest request
    ) {
        return nudgeService.sendAudioNudge(currentUser.userId(), id, request.soundId());
    }

    @PostMapping("/{id}/call-escalation")
    public CallEscalationResponse requestCallEscalation(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return nudgeService.requestEmergencyCall(currentUser.userId(), id);
    }

    @GetMapping("/{id}/nudges")
    public List<NudgeHistoryResponse> listInstanceNudges(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return nudgeService.listInstanceNudges(currentUser.userId(), id);
    }
}
