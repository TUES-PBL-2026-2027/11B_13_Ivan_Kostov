package com.wakalrm.api.groups;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "group_members")
public class GroupMemberEntity {

    @EmbeddedId
    private GroupMemberId id;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 10)
    private GroupRole role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected GroupMemberEntity() {
    }

    public GroupMemberEntity(UUID groupId, UUID userId, GroupRole role, Instant joinedAt) {
        this.id = new GroupMemberId(groupId, userId);
        this.role = role;
        this.joinedAt = joinedAt;
    }

    public GroupMemberId getId() {
        return id;
    }

    public UUID getGroupId() {
        return id.getGroupId();
    }

    public UUID getUserId() {
        return id.getUserId();
    }

    public GroupRole getRole() {
        return role;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
