package com.platform.uop.integrations.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import tools.jackson.databind.json.JsonMapper;
import com.platform.uop.AbstractPostgresIntegrationTest;
import com.platform.uop.auth.dto.LoginRequest;
import com.platform.uop.monitor.entity.Monitor;
import com.platform.uop.monitor.repository.MonitorRepository;
import com.platform.uop.proto.v1.MonitorDescriptor;
import com.platform.uop.users.entity.User;
import com.platform.uop.users.enums.UserRole;
import com.platform.uop.users.enums.UserStatus;
import com.platform.uop.users.repository.UserRepository;
import com.platform.uop.workspace.entity.Workspace;
import com.platform.uop.workspace.entity.WorkspaceMember;
import com.platform.uop.workspace.enums.WorkspaceRole;
import com.platform.uop.workspace.repository.WorkspaceMemberRepository;
import com.platform.uop.workspace.repository.WorkspaceRepository;

import org.springframework.mock.web.MockHttpSession;

@Tag("e2e")
@Testcontainers
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class RetentionControllerIT extends AbstractPostgresIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private JsonMapper objectMapper;

  @Autowired
  private UserRepository userRepository;

  @Autowired
  private WorkspaceRepository workspaceRepository;

  @Autowired
  private WorkspaceMemberRepository workspaceMemberRepository;

  @Autowired
  private MonitorRepository monitorRepository;

  @Autowired
  private PasswordEncoder passwordEncoder;

  private UUID workspaceId;
  private UUID monitorId;
  private MockHttpSession ownerSession;
  private MockHttpSession memberSession;
  private MockHttpSession unauthenticatedSession;

  @BeforeEach
  void setUp() throws Exception {
    monitorRepository.deleteAll();
    workspaceMemberRepository.deleteAll();
    workspaceRepository.deleteAll();
    userRepository.deleteAll();

    createUser("owner@example.com", "password123", UserRole.USER, UserStatus.ACTIVE);
    createUser("member@example.com", "password123", UserRole.USER, UserStatus.ACTIVE);

    ownerSession = new MockHttpSession();
    memberSession = new MockHttpSession();
    unauthenticatedSession = new MockHttpSession();

    login("owner@example.com", "password123", ownerSession);
    login("member@example.com", "password123", memberSession);

    Workspace workspace = workspaceRepository.save(new Workspace("Test Workspace", "Test Description"));
    workspaceId = workspace.getId();

    workspaceMemberRepository.saveAll(List.of(
        new WorkspaceMember(workspace,
            userRepository.findByEmail("owner@example.com").orElseThrow(),
            WorkspaceRole.OWNER),
        new WorkspaceMember(workspace,
            userRepository.findByEmail("member@example.com").orElseThrow(),
            WorkspaceRole.MEMBER)));

    Workspace ws = workspaceRepository.findById(workspaceId).orElseThrow();
    Monitor monitor = monitorRepository.save(new Monitor(ws, descriptor("desc-1", true)));
    monitorId = monitor.getId();
  }

  private UUID createUser(String email, String password, UserRole role, UserStatus status) {
    User user = User.builder()
        .id(UUID.randomUUID())
        .email(email)
        .passwordHash(passwordEncoder.encode(password))
        .role(role)
        .status(status)
        .createdAt(Instant.now())
        .updatedAt(Instant.now())
        .build();
    return userRepository.save(user).getId();
  }

  private void login(String email, String password, MockHttpSession session) throws Exception {
    mockMvc.perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(email, password)))
                .session(session))
        .andExpect(status().isOk());
  }

  private static MonitorDescriptor descriptor(String id, boolean active) {
    return MonitorDescriptor.newBuilder()
        .setId(id)
        .setName("Test Monitor")
        .setDescription("A test monitor")
        .setVersion("1.0.0")
        .setActive(active)
        .build();
  }

  @Test
  @DisplayName("Should return default 30 day retention when no policy configured")
  void getRetentionPolicy_returnsDefault_WhenNoneConfigured() throws Exception {
    mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(ownerSession))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.monitorId").value(monitorId.toString()))
        .andExpect(jsonPath("$.retentionDays").value(30));
  }

  @Test
  @DisplayName("Should set and retrieve retention policy")
  void setAndGetRetentionPolicy_Success() throws Exception {
    mockMvc.perform(put("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(ownerSession)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"retentionDays\":14}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.retentionDays").value(14));

    mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(ownerSession))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.retentionDays").value(14));
  }

  @Test
  @DisplayName("Should reject retention policy below one day")
  void setRetentionPolicy_invalidDays_Rejected() throws Exception {
    mockMvc.perform(put("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(ownerSession)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"retentionDays\":0}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("Should reject retention endpoints for non-manager")
  void retentionEndpoints_forbiddenForMember() throws Exception {
    mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(memberSession))
        .andExpect(status().isForbidden());

    mockMvc.perform(put("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(memberSession)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"retentionDays\":7}"))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Should reject retention endpoints without authentication")
  void retentionEndpoints_unauthenticated_Rejected() throws Exception {
    mockMvc.perform(get("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(unauthenticatedSession))
        .andExpect(status().isUnauthorized());

    mockMvc.perform(put("/api/v1/workspaces/{workspaceId}/monitors/{monitorId}/retention",
            workspaceId, monitorId)
        .session(unauthenticatedSession)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"retentionDays\":7}"))
        .andExpect(status().isUnauthorized());
  }
}
