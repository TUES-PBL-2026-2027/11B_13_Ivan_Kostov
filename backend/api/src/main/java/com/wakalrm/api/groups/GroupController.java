package com.wakalrm.api.groups;

import com.wakalrm.api.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService groupService;

    public GroupController(GroupService groupService) {
        this.groupService = groupService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupSummaryResponse createGroup(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody CreateGroupRequest request
    ) {
        return groupService.createGroup(currentUser.userId(), request);
    }

    @PostMapping("/join")
    public GroupSummaryResponse joinGroup(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @Valid @RequestBody JoinGroupRequest request
    ) {
        return groupService.joinGroup(currentUser.userId(), request);
    }

    @GetMapping
    public List<GroupSummaryResponse> listGroups(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return groupService.listUserGroups(currentUser.userId());
    }

    @GetMapping("/{id}/board")
    public GroupBoardResponse getGroupBoard(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID id
    ) {
        return groupService.getGroupBoard(currentUser.userId(), id);
    }
}
