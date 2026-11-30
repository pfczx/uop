package com.platform.uop.unit.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.platform.uop.auth.security.UserPrincipal;
import com.platform.uop.users.entity.User;
import com.platform.uop.users.enums.UserRole;
import com.platform.uop.users.enums.UserStatus;
import com.platform.uop.workspace.enums.WorkspaceRole;
import com.platform.uop.workspace.repository.WorkspaceMemberRepository;
import com.platform.uop.workspace.security.WorkspaceSecurity;

@ExtendWith(MockitoExtension.class)
class WorkspaceSecurityPrincipalTest {

  @Mock
  private WorkspaceMemberRepository workspaceMemberRepository;

  @InjectMocks
  private WorkspaceSecurity workspaceSecurity;

  private static UserPrincipal principal(UUID userId) {
    User user = User.builder()
        .id(userId)
        .email("user@example.com")
        .passwordHash("hash")
        .role(UserRole.USER)
        .status(UserStatus.ACTIVE)
        .createdAt(Instant.now())
        .build();
    return new UserPrincipal(user);
  }

  @Test
  void canManageMembers_principal_true() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserIdAndRoleIn(
        workspaceId, userId, List.of(WorkspaceRole.OWNER, WorkspaceRole.ADMIN)))
        .thenReturn(true);

    assertThat(workspaceSecurity.canManageMembers(workspaceId, principal(userId))).isTrue();
  }

  @Test
  void canManageMembers_principal_false() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserIdAndRoleIn(
        workspaceId, userId, List.of(WorkspaceRole.OWNER, WorkspaceRole.ADMIN)))
        .thenReturn(false);

    assertThat(workspaceSecurity.canManageMembers(workspaceId, principal(userId))).isFalse();
  }

  @Test
  void isOwner_principal_true() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserIdAndRole(
        workspaceId, userId, WorkspaceRole.OWNER))
        .thenReturn(true);

    assertThat(workspaceSecurity.isOwner(workspaceId, principal(userId))).isTrue();
  }

  @Test
  void isOwner_principal_false() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserIdAndRole(
        workspaceId, userId, WorkspaceRole.OWNER))
        .thenReturn(false);

    assertThat(workspaceSecurity.isOwner(workspaceId, principal(userId))).isFalse();
  }

  @Test
  void isMember_principal_true() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId))
        .thenReturn(true);

    assertThat(workspaceSecurity.isMember(workspaceId, principal(userId))).isTrue();
  }

  @Test
  void isMember_principal_false() {
    UUID workspaceId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();
    when(workspaceMemberRepository.existsByWorkspaceIdAndUserId(workspaceId, userId))
        .thenReturn(false);

    assertThat(workspaceSecurity.isMember(workspaceId, principal(userId))).isFalse();
  }
}