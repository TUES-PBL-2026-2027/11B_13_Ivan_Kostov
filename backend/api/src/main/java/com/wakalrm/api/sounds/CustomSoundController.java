package com.wakalrm.api.sounds;

import com.wakalrm.api.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/sounds")
public class CustomSoundController {

    private final CustomSoundService customSoundService;

    public CustomSoundController(CustomSoundService customSoundService) {
        this.customSoundService = customSoundService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreateSoundResponse createSound(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateSoundRequest request
    ) {
        return customSoundService.createSound(currentUser.userId(), request);
    }

    @GetMapping
    public List<SoundResponse> listSounds(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return customSoundService.listMySounds(currentUser.userId());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSound(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        customSoundService.deleteSound(currentUser.userId(), id);
    }
}
