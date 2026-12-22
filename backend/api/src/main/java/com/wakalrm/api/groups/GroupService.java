package com.wakalrm.api.groups;

import com.wakalrm.api.common.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class GroupService {

    private static final String INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int INVITE_LENGTH = 8;

    private final GroupRepository groupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupBoardQueryRepository groupBoardQueryRepository;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    public GroupService(
            GroupRepository groupRepository,
            GroupMemberRepository groupMemberRepository,
            GroupBoardQueryRepository groupBoardQueryRepository,
            Clock clock
    ) {
        this.groupRepository = groupRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.groupBoardQueryRepository = groupBoardQueryRepository;
        this.clock = clock;
    }

    @Transactional
    public GroupSummaryResponse createGroup(UUID userId, CreateGroupRequest request) {
        String trimmedName = request.name().trim();
        Instant now = Instant.now(clock);
        String inviteCode = generateUniqueInviteCode();

        GroupEntity group = groupRepository.save(new GroupEntity(trimmedName, inviteCode, userId, now));
        groupMemberRepository.save(new GroupMemberEntity(group.getId(), userId, GroupRole.OWNER, now));

        return new GroupSummaryResponse(
                group.getId(),
                group.getName(),
                group.getInviteCode(),
                GroupRole.OWNER,
                1L,
                group.getCreatedAt()
        );
    }

    @Transactional
    public GroupSummaryResponse joinGroup(UUID userId, JoinGroupRequest request) {
        String normalizedCode = request.inviteCode().trim().toUpperCase(Locale.ROOT);
        GroupEntity group = groupRepository.findByInviteCodeIgnoreCase(normalizedCode)
                .orElseThrow(() -> ApiException.notFound("Group with invite code not found"));

        if (groupMemberRepository.existsByIdGroupIdAndIdUserId(group.getId(), userId)) {
            throw ApiException.conflict("You are already a member of this group");
        }

        groupMemberRepository.save(new GroupMemberEntity(group.getId(), userId, GroupRole.MEMBER, Instant.now(clock)));
        long memberCount = groupMemberRepository.countByIdGroupId(group.getId());

        return new GroupSummaryResponse(
                group.getId(),
                group.getName(),
                group.getInviteCode(),
                GroupRole.MEMBER,
                memberCount,
                group.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<GroupSummaryResponse> listUserGroups(UUID userId) {
        List<GroupMemberEntity> memberships = groupMemberRepository.findAllByIdUserIdOrderByJoinedAtAsc(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }

        List<UUID> groupIds = memberships.stream().map(GroupMemberEntity::getGroupId).toList();
        Map<UUID, GroupEntity> groupsById = groupRepository.findAllById(groupIds).stream()
                .collect(Collectors.toMap(GroupEntity::getId, Function.identity()));

        return memberships.stream()
                .map(m -> {
                    GroupEntity group = groupsById.get(m.getGroupId());
                    long memberCount = groupMemberRepository.countByIdGroupId(group.getId());
                    return new GroupSummaryResponse(
                            group.getId(),
                            group.getName(),
                            group.getInviteCode(),
                            m.getRole(),
                            memberCount,
                            group.getCreatedAt()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public GroupBoardResponse getGroupBoard(UUID userId, UUID groupId) {
        GroupEntity group = groupRepository.findById(groupId)
                .orElseThrow(() -> ApiException.notFound("Group not found"));

        if (!groupMemberRepository.existsByIdGroupIdAndIdUserId(groupId, userId)) {
            throw ApiException.forbidden("You are not a member of this group");
        }

        List<GroupBoardEntryResponse> entries = groupBoardQueryRepository.findLiveBoardByGroupId(groupId);
        return new GroupBoardResponse(group.getId(), group.getName(), group.getInviteCode(), entries);
    }

    private String generateUniqueInviteCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder(INVITE_LENGTH);
            for (int i = 0; i < INVITE_LENGTH; i++) {
                sb.append(INVITE_ALPHABET.charAt(secureRandom.nextInt(INVITE_ALPHABET.length())));
            }
            String candidate = sb.toString();
            if (!groupRepository.existsByInviteCode(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Failed to generate a unique group invite code");
    }
}
