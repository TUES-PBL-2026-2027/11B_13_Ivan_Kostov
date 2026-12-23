package com.wakalrm.api.demo;

import com.wakalrm.api.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/demo")
@ConditionalOnProperty(name = "wakalrm.demo.enabled", havingValue = "true", matchIfMissing = true)
public class DemoController {

    private final DemoService demoService;

    public DemoController(DemoService demoService) {
        this.demoService = demoService;
    }

    @GetMapping("/timers")
    public DemoTimersResponse getTimers() {
        return demoService.getTimers();
    }

    @PostMapping("/timers")
    public DemoTimersResponse updateTimers(@Valid @RequestBody(required = false) DemoTimersRequest request) {
        return demoService.updateTimers(request);
    }

    @PostMapping("/trigger-now/{alarmId}")
    public DemoTriggerResponse triggerNow(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID alarmId,
            @RequestParam(defaultValue = "false") boolean immediate
    ) {
        return demoService.triggerNow(currentUser.userId(), alarmId, immediate);
    }
}
